package com.reglementation.discipline;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.annotation.DirtiesContext;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;

import com.reglementation.discipline.application.DeposerDossier;
import com.reglementation.discipline.application.GererSuspensions;
import com.reglementation.discipline.application.JugerDossier;
import com.reglementation.discipline.domain.commun.AccesRefuseException;
import com.reglementation.discipline.domain.commun.RegleMetierException;
import com.reglementation.discipline.domain.dossier.CibleContestee;
import com.reglementation.discipline.domain.dossier.Deposant;
import com.reglementation.discipline.domain.dossier.EffetDecide;
import com.reglementation.discipline.domain.dossier.RoleDeposant;
import com.reglementation.discipline.domain.dossier.StatutDossier;
import com.reglementation.discipline.domain.dossier.TypeCible;
import com.reglementation.discipline.domain.dossier.TypeDossier;
import com.reglementation.discipline.domain.dossier.TypeEffet;
import com.reglementation.discipline.domain.dossier.Verdict;
import com.reglementation.discipline.infrastructure.messaging.ArbitrageEventsListener;
import com.reglementation.discipline.infrastructure.messaging.JoueursEventsListener;
import com.reglementation.discipline.infrastructure.messaging.ReglementEventsListener;

/** Match events in, suspensions out, on real PostgreSQL; skipped without Docker. */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = "eureka.client.enabled=false")
@DirtiesContext
class SuspensionsIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17-alpine");

    @Container
    @ServiceConnection
    static KafkaContainer kafka = new KafkaContainer("apache/kafka:4.3.2");

    @Autowired
    ReglementEventsListener reglements;
    @Autowired
    ArbitrageEventsListener arbitrage;
    @Autowired
    JoueursEventsListener joueurs;
    @Autowired
    GererSuspensions suspensions;
    @Autowired
    DeposerDossier deposer;
    @Autowired
    JugerDossier juger;

    final UUID reglement = UUID.randomUUID();
    final UUID competition = UUID.randomUUID();
    final UUID equipe = UUID.randomUUID();
    final UUID joueur = UUID.randomUUID();
    Instant horloge = Instant.parse("2027-01-01T15:00:00Z");

    @BeforeEach
    void reglementPublie() throws Exception {
        reglements.on(envelope("VersionReglementPubliee", reglement, null, """
                {"version":1,"contenu":{"bareme":[{"codeSanction":"EXCLUSION","motif":"Rouge","matchsSuspension":1}],
                 "cumulAvertissements":{"seuil":3,"matchsSuspension":1},
                 "delais":{"confirmationReserveJoursOuvres":2,"reclamationJoursOuvres":2,"appelJours":7}}}"""));
        joueurs.on(envelope("EntraineurAffecte", UUID.randomUUID(), null,
                "{\"entraineurId\":\"coach\",\"equipeId\":\"%s\"}".formatted(equipe)));
    }

    @Test
    void joueur_exclu_manque_le_match_suivant_puis_rejoue() throws Exception {
        var match = coupEnvoi();
        sanction(match, "EXCLUSION");
        cloture(match, "NORMALE");
        assertThat(suspensions.enCours(joueur)).as("the match of the red card does not count").hasSize(1);

        cloture(coupEnvoi(), "ARRET");
        assertThat(suspensions.enCours(joueur)).as("an abandoned match does not count").hasSize(1);

        cloture(coupEnvoi(), "NORMALE");
        assertThat(suspensions.enCours(joueur)).isEmpty();
    }

    @Test
    void rouge_annule_par_la_var_ne_suspend_pas() throws Exception {
        var match = coupEnvoi();
        var rouge = sanction(match, "EXCLUSION");
        annuler(match, rouge);
        assertThat(suspensions.enCours(joueur)).isEmpty();
    }

    @Test
    void trois_avertissements_en_trois_matchs_suspendent_une_seule_fois() throws Exception {
        for (int i = 0; i < 3; i++) {
            assertThat(suspensions.enCours(joueur)).isEmpty();
            var match = coupEnvoi();
            sanction(match, "AVERTISSEMENT");
            cloture(match, "NORMALE");
        }
        assertThat(suspensions.enCours(joueur)).hasSize(1);

        var suivant = coupEnvoi();
        cloture(suivant, "NORMALE");
        assertThat(suspensions.enCours(joueur)).as("served, and the three cautions are used up").isEmpty();
    }

    @Test
    void deux_jaunes_dans_un_match_ne_comptent_pas_dans_le_cumul() throws Exception {
        var premier = coupEnvoi();
        sanction(premier, "AVERTISSEMENT");
        cloture(premier, "NORMALE");
        var second = coupEnvoi();
        sanction(second, "AVERTISSEMENT");
        sanction(second, "AVERTISSEMENT");
        sanction(second, "EXCLUSION");
        cloture(second, "NORMALE");

        assertThat(suspensions.enCours(joueur)).singleElement()
                .satisfies(s -> assertThat(s.getMotif().name()).isEqualTo("EXCLUSION"));
    }

    @Test
    void appel_accepte_annule_le_rouge_et_la_suspension() throws Exception {
        var match = coupEnvoi();
        var rouge = sanction(match, "EXCLUSION");
        cloture(match, "NORMALE");
        var cible = new CibleContestee(TypeCible.SANCTION, rouge);
        assertThatThrownBy(() -> deposer.deposer(new Deposant("intrus", RoleDeposant.ENTRAINEUR, equipe), match, cible, "x"))
                .isInstanceOf(AccesRefuseException.class);

        var dossier = deposer.deposer(new Deposant("coach", RoleDeposant.ENTRAINEUR, equipe), match, cible, "Erreur");
        juger.instruire(dossier.getId(), "commission", "Vidéo vue");
        juger.decider(dossier.getId(), Verdict.FONDEE, new EffetDecide(TypeEffet.ANNULER_SANCTION, null, null, null),
                "Contact inexistant", "commission");

        assertThat(suspensions.enCours(joueur)).isEmpty();
        var relu = deposer.consulter(dossier.getId(), "coach", false);
        assertThat(relu.getStatut()).isEqualTo(StatutDossier.CLOS);
        assertThat(relu.getDecisions()).hasSize(1);
        assertThat(juger.journal(dossier.getId())).extracting(l -> l.action())
                .containsExactly("DEPOT", "INSTRUCTION", "DECISION");
    }

    @Test
    void reserve_confirmee_ouvre_un_dossier_et_devient_caduque_apres_le_delai() throws Exception {
        var coach = new Deposant("coach", RoleDeposant.ENTRAINEUR, equipe);
        var match = coupEnvoi();
        var reserve = new CibleContestee(TypeCible.RESERVE, reserve(match));
        cloture(match, "NORMALE");
        assertThat(deposer.deposer(coach, match, reserve, "Joueur non qualifié").getType())
                .isEqualTo(TypeDossier.RESERVE_QUALIFICATION);

        horloge = Instant.parse("2026-01-05T15:00:00Z"); // long before today
        var ancien = coupEnvoi();
        var oubliee = new CibleContestee(TypeCible.RESERVE, reserve(ancien));
        cloture(ancien, "NORMALE");
        assertThatThrownBy(() -> deposer.deposer(coach, ancien, oubliee, "Trop tard"))
                .isInstanceOf(RegleMetierException.class).hasMessageContaining("délai");
    }

    @Test
    void rapport_de_l_arbitre_ajoute_une_suspension_purgee_apres_l_automatique() throws Exception {
        var match = coupEnvoi();
        sanction(match, "EXCLUSION");
        cloture(match, "NORMALE");
        arbitrage.on(envelope("RapportDeMatchDepose", UUID.randomUUID(), match,
                "{\"matchId\":\"%s\",\"texte\":\"Insultes\"}".formatted(match)));
        var rapport = juger.lister(StatutDossier.DEPOSE).stream().filter(d -> d.getMatchId().equals(match))
                .findFirst().orElseThrow();
        juger.instruire(rapport.getId(), "commission", "Rapport lu");
        juger.decider(rapport.getId(), Verdict.FONDEE, new EffetDecide(TypeEffet.SUSPENDRE, equipe, joueur, 1),
                "Insultes", "commission");
        assertThat(suspensions.enCours(joueur)).hasSize(2);

        cloture(coupEnvoi(), "NORMALE");
        assertThat(suspensions.enCours(joueur)).as("one match serves one suspension").hasSize(1);
        cloture(coupEnvoi(), "NORMALE");
        assertThat(suspensions.enCours(joueur)).isEmpty();
    }

    private UUID reserve(UUID match) throws Exception {
        var id = UUID.randomUUID();
        arbitrage.on(envelope("ReserveFormulee", UUID.randomUUID(), match, """
                {"matchId":"%s","reserveId":"%s","typeReserve":"QUALIFICATION_PARTICIPATION","equipeId":"%s"}"""
                .formatted(match, id, equipe)));
        return id;
    }

    private UUID coupEnvoi() throws Exception {
        var match = UUID.randomUUID();
        arbitrage.on(envelope("MatchDemarre", UUID.randomUUID(), match, """
                {"matchId":"%s","competitionId":"%s","equipeDomicileId":"%s","equipeExterieurId":"%s",
                 "reglementId":"%s","versionReglement":1}"""
                .formatted(match, competition, equipe, UUID.randomUUID(), reglement)));
        return match;
    }

    private UUID sanction(UUID match, String code) throws Exception {
        var id = UUID.randomUUID();
        arbitrage.on(envelope("SanctionAppliquee", UUID.randomUUID(), match, """
                {"matchId":"%s","competitionId":"%s","sanctionId":"%s","equipeId":"%s","personneId":"%s",
                 "codeSanction":"%s"}""".formatted(match, competition, id, equipe, joueur, code)));
        return id;
    }

    private void annuler(UUID match, UUID sanction) throws Exception {
        arbitrage.on(envelope("SanctionAnnulee", UUID.randomUUID(), match,
                "{\"sanctionId\":\"%s\",\"motif\":\"VAR\"}".formatted(sanction)));
    }

    private void cloture(UUID match, String motifFin) throws Exception {
        arbitrage.on(envelope("FeuilleDeMatchCloturee", UUID.randomUUID(), match,
                "{\"matchId\":\"%s\",\"motifFin\":\"%s\"}".formatted(match, motifFin)));
    }

    /** Each event happens one hour after the previous one. */
    private String envelope(String type, UUID aggregateId, UUID matchId, String payload) {
        horloge = horloge.plusSeconds(3600);
        return """
                {"eventId":"%s","type":"%s","schemaVersion":1,"occurredAt":"%s","producer":"test",
                 "aggregateId":"%s","matchId":%s,"correlationId":"%s","payload":%s}"""
                .formatted(UUID.randomUUID(), type, horloge, aggregateId,
                        matchId == null ? "null" : "\"" + matchId + "\"", UUID.randomUUID(), payload);
    }
}
