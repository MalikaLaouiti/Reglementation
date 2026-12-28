package com.reglementation.arbitrage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;

import com.reglementation.arbitrage.application.ArbitrerMatch;
import com.reglementation.arbitrage.application.CloturerMatch;
import com.reglementation.arbitrage.application.PreparerMatch;
import com.reglementation.arbitrage.domain.commun.AccesRefuseException;
import com.reglementation.arbitrage.domain.commun.RegleMetierException;
import com.reglementation.arbitrage.domain.regles.VersionReglementRef;
import com.reglementation.arbitrage.infrastructure.messaging.ArbitreEventsListener;
import com.reglementation.arbitrage.infrastructure.messaging.DisciplineEventsListener;
import com.reglementation.arbitrage.infrastructure.messaging.JoueursEventsListener;
import com.reglementation.arbitrage.infrastructure.messaging.ReglementEventsListener;

/**
 * Real PostgreSQL and Kafka; skipped (not failed) without Docker.
 * @Testcontainers first, so containers stop after the Spring context (see the kafka-event skill).
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = "eureka.client.enabled=false")
@DirtiesContext
class MessagingIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17-alpine");

    @Container
    @ServiceConnection
    static KafkaContainer kafka = new KafkaContainer("apache/kafka:4.3.2");

    @Autowired
    ArbitreEventsListener arbitres;
    @Autowired
    JoueursEventsListener joueurs;
    @Autowired
    ReglementEventsListener reglements;
    @Autowired
    DisciplineEventsListener discipline;
    @Autowired
    CloturerMatch cloturer;
    @Autowired
    PreparerMatch preparer;
    @Autowired
    ArbitrerMatch arbitrer;
    @Autowired
    JdbcTemplate jdbc;

    final UUID reglementId = UUID.randomUUID();
    final UUID matchId = UUID.randomUUID();
    final UUID domicile = UUID.randomUUID();
    final UUID exterieur = UUID.randomUUID();
    final List<UUID> tDom = IntStream.range(0, 11).mapToObj(i -> UUID.randomUUID()).toList();
    final List<UUID> tExt = IntStream.range(0, 11).mapToObj(i -> UUID.randomUUID()).toList();

    static String envelope(String type, UUID aggregateId, UUID matchId, String payload) {
        return """
                {"eventId":"%s","type":"%s","schemaVersion":1,"occurredAt":"2026-12-19T10:00:00Z",
                 "producer":"test","aggregateId":"%s","matchId":%s,"correlationId":"%s","payload":%s}"""
                .formatted(UUID.randomUUID(), type, aggregateId, matchId == null ? "null" : "\"" + matchId + "\"",
                        UUID.randomUUID(), payload);
    }

    String versionPubliee() {
        return envelope("VersionReglementPubliee", reglementId, null, """
                {"aggregateId":"%s","version":1,"contenu":{
                  "structure":{"nombrePeriodes":2,"dureePeriodeMinutes":45,"joueursSurTerrain":11,"joueursMinimum":7,
                               "remplacantsInscritsMax":12,"remplacementsMax":5,"retourRemplacementAutorise":false},
                  "modeleScore":"BUTS","format":"CHAMPIONNAT",
                  "departage":{"methode":"AUCUNE","nombrePeriodesProlongation":0,"dureePeriodeProlongationMinutes":0},
                  "decisionsDeJeu":[{"code":"COUP_FRANC_DIRECT","libelle":"Coup franc direct"}],
                  "sanctions":[{"code":"AVERTISSEMENT","libelle":"Jaune"},{"code":"EXCLUSION","libelle":"Rouge"}],
                  "avertissementsPourExclusion":2,"varUtilisee":true}}""".formatted(reglementId));
    }

    void preparerProjections() throws Exception {
        reglements.on(versionPubliee());
        arbitres.on(envelope("ArbitreDesigne", UUID.randomUUID(), matchId,
                "{\"matchId\":\"%s\",\"arbitreId\":\"arbitre-1\"}".formatted(matchId)));
        joueurs.on(envelope("EntraineurAffecte", domicile, null,
                "{\"entraineurId\":\"coach-dom\",\"equipeId\":\"%s\"}".formatted(domicile)));
        joueurs.on(envelope("EntraineurAffecte", exterieur, null,
                "{\"entraineurId\":\"coach-ext\",\"equipeId\":\"%s\"}".formatted(exterieur)));
        for (var j : tDom) joueurs.on(envelope("LicenceValidee", j, null,
                "{\"joueurId\":\"%s\",\"equipeId\":\"%s\"}".formatted(j, domicile)));
        for (var j : tExt) joueurs.on(envelope("LicenceValidee", j, null,
                "{\"joueurId\":\"%s\",\"equipeId\":\"%s\"}".formatted(j, exterieur)));
    }

    PreparerMatch.Ouverture ouverture(String arbitre) {
        return new PreparerMatch.Ouverture(matchId, UUID.randomUUID(), domicile, exterieur,
                new VersionReglementRef(reglementId, 1), arbitre);
    }

    @Test
    void un_evenement_rejoue_n_est_pas_reapplique() throws Exception {
        var licence = "{\"joueurId\":\"%s\",\"equipeId\":\"%s\"}".formatted(tDom.get(0), domicile);
        var validee = envelope("LicenceValidee", tDom.get(0), null, licence);
        joueurs.on(validee);
        joueurs.on(envelope("LicenceRetiree", tDom.get(0), null, licence));

        joueurs.on(validee); // redelivered by Kafka (at-least-once)

        assertThat(jdbc.queryForObject("select count(*) from licence where joueur_id = ?", Integer.class, tDom.get(0)))
                .as("the replay must not give the licence back").isZero();
    }

    @Test
    void match_prepare_avec_les_projections_puis_coup_envoi_publie() throws Exception {
        preparerProjections();
        var feuille = preparer.ouvrir(ouverture("arbitre-1"));
        preparer.deposerComposition(feuille.getId(), "coach-dom",
                new PreparerMatch.Composition(domicile, tDom, List.of(), List.of(), tDom.get(0)));
        preparer.deposerComposition(feuille.getId(), "coach-ext",
                new PreparerMatch.Composition(exterieur, tExt, List.of(), List.of(), tExt.get(0)));

        preparer.donnerCoupEnvoi(feuille.getId(), "arbitre-1");
        arbitrer.appliquerSanction(feuille.getId(), "arbitre-1", domicile, tDom.get(2), "AVERTISSEMENT", null, 12, null);
        arbitrer.appliquerSanction(feuille.getId(), "arbitre-1", domicile, tDom.get(2), "AVERTISSEMENT", null, 70, null);

        assertThat(jdbc.queryForList("select payload->>'type' from outbox where message_key = ? order by seq",
                String.class, matchId.toString())).containsExactly("CompositionDeposee", "CompositionDeposee",
                "MatchDemarre", "SanctionAppliquee", "SanctionAppliquee", "SanctionAppliquee");
        await().atMost(Duration.ofSeconds(15)).until(() -> jdbc.queryForObject(
                "select bool_and(published_at is not null) from outbox where message_key = ?", Boolean.class,
                matchId.toString()));
    }

    @Test
    void joueur_suspendu_refuse_puis_accepte_une_fois_la_suspension_purgee() throws Exception {
        preparerProjections();
        var feuille = preparer.ouvrir(ouverture("arbitre-1"));
        var suspension = UUID.randomUUID();
        var composition = new PreparerMatch.Composition(domicile, tDom, List.of(), List.of(), tDom.get(0));

        discipline.on(suspensionPrononcee(UUID.randomUUID(), UUID.randomUUID())); // another competition
        discipline.on(suspensionPrononcee(suspension, feuille.getCompetitionId()));
        assertThatThrownBy(() -> preparer.deposerComposition(feuille.getId(), "coach-dom", composition))
                .isInstanceOf(RegleMetierException.class).hasMessageContaining(tDom.get(4).toString());

        discipline.on(envelope("SuspensionPurgee", suspension, UUID.randomUUID(), "{}"));
        preparer.deposerComposition(feuille.getId(), "coach-dom", composition);
    }

    @Test
    void noms_numeros_et_faits_du_match() throws Exception {
        preparerProjections();
        var remplacant = UUID.randomUUID();
        joueurs.on(envelope("EquipeNommee", domicile, null, "{\"equipeId\":\"%s\",\"nom\":\"Lions\"}".formatted(domicile)));
        joueurs.on(envelope("LicenceValidee", tDom.get(9), null,
                "{\"joueurId\":\"%s\",\"equipeId\":\"%s\",\"nom\":\"Rayen Sassi\",\"numero\":10}".formatted(tDom.get(9), domicile)));
        joueurs.on(envelope("LicenceValidee", tDom.get(9), null, // without a name: the known one stays
                "{\"joueurId\":\"%s\",\"equipeId\":\"%s\"}".formatted(tDom.get(9), domicile)));
        joueurs.on(envelope("LicenceValidee", remplacant, null,
                "{\"joueurId\":\"%s\",\"equipeId\":\"%s\"}".formatted(remplacant, domicile)));
        var id = preparer.ouvrir(ouverture("arbitre-1")).getId();
        preparer.deposerComposition(id, "coach-dom",
                new PreparerMatch.Composition(domicile, tDom, List.of(remplacant), List.of(), tDom.get(0)));
        preparer.deposerComposition(id, "coach-ext",
                new PreparerMatch.Composition(exterieur, tExt, List.of(), List.of(), tExt.get(0)));
        preparer.donnerCoupEnvoi(id, "arbitre-1");
        arbitrer.appliquerSanction(id, "arbitre-1", domicile, tDom.get(9), "EXCLUSION", null, 30, "Tacle dangereux");
        arbitrer.remplacer(id, "arbitre-1", domicile, tDom.get(1), remplacant, 20);

        assertThat(preparer.inscriptions(id)).filteredOn(i -> i.inscription().getPersonneId().equals(tDom.get(9)))
                .singleElement().satisfies(i -> {
                    assertThat(i.nom()).isEqualTo("Rayen Sassi");
                    assertThat(i.numero()).isEqualTo(10);
                    assertThat(i.nomEquipe()).isEqualTo("Lions");
                });
        assertThat(preparer.inscriptions(id)).filteredOn(i -> i.inscription().getEquipeId().equals(exterieur))
                .hasSize(11).allSatisfy(i -> assertThat(i.nom()).isNull());
        assertThat(preparer.faits(id)).extracting(f -> f.type(), f -> f.minute(), f -> f.autrePersonneId(), f -> f.detail())
                .containsExactly(tuple("REMPLACEMENT", 20, remplacant, null), tuple("EXCLUSION", 30, null, "Tacle dangereux"));
    }

    private String suspensionPrononcee(UUID id, UUID competitionId) {
        return envelope("SuspensionPrononcee", id, UUID.randomUUID(),
                "{\"competitionId\":\"%s\",\"personneId\":\"%s\"}".formatted(competitionId, tDom.get(4)));
    }

    @Test
    void sanction_annulee_en_appel_corrige_la_feuille_et_le_publie() throws Exception {
        preparerProjections();
        var id = preparer.ouvrir(ouverture("arbitre-1")).getId();
        preparer.deposerComposition(id, "coach-dom",
                new PreparerMatch.Composition(domicile, tDom, List.of(), List.of(), tDom.get(0)));
        preparer.deposerComposition(id, "coach-ext",
                new PreparerMatch.Composition(exterieur, tExt, List.of(), List.of(), tExt.get(0)));
        preparer.donnerCoupEnvoi(id, "arbitre-1");
        var rouge = arbitrer.appliquerSanction(id, "arbitre-1", domicile, tDom.get(2), "EXCLUSION", null, 12, null);
        arbitrer.terminerPeriode(id, "arbitre-1");
        arbitrer.terminerPeriode(id, "arbitre-1");
        cloturer.cloturer(id, "arbitre-1", tDom.get(0), tExt.get(0));

        discipline.on(envelope("SanctionAnnuleeParDecision", UUID.randomUUID(), matchId,
                "{\"matchId\":\"%s\",\"sanctionId\":\"%s\",\"motif\":\"Appel\"}".formatted(matchId, rouge)));

        assertThat(jdbc.queryForObject("select annulee from sanction where id = ?", Boolean.class, rouge)).isTrue();
        assertThat(jdbc.queryForObject("select count(*) from outbox where message_key = ? and payload->>'type' = ?",
                Integer.class, matchId.toString(), "SanctionAnnulee")).isEqualTo(1);
    }

    @Test
    void refus_sans_designation_sans_version_ou_par_un_autre_entraineur() throws Exception {
        preparerProjections();
        assertThatThrownBy(() -> preparer.ouvrir(ouverture("arbitre-inconnu"))).isInstanceOf(AccesRefuseException.class);
        assertThatThrownBy(() -> preparer.ouvrir(new PreparerMatch.Ouverture(matchId, UUID.randomUUID(), domicile,
                exterieur, new VersionReglementRef(reglementId, 9), "arbitre-1"))).isInstanceOf(RegleMetierException.class);

        var feuille = preparer.ouvrir(ouverture("arbitre-1"));
        assertThatThrownBy(() -> preparer.deposerComposition(feuille.getId(), "coach-ext",
                new PreparerMatch.Composition(domicile, tDom, List.of(), List.of(), tDom.get(0))))
                .isInstanceOf(AccesRefuseException.class);
        var nonLicencies = IntStream.range(0, 11).mapToObj(i -> UUID.randomUUID()).toList();
        assertThatThrownBy(() -> preparer.deposerComposition(feuille.getId(), "coach-dom",
                new PreparerMatch.Composition(domicile, nonLicencies, List.of(), List.of(), nonLicencies.get(0))))
                .hasMessageContaining("licence");
    }
}
