package com.reglementation.arbitrage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.reglementation.arbitrage.domain.commun.RegleMetierException;
import com.reglementation.arbitrage.domain.feuille.FeuilleDeMatch;
import com.reglementation.arbitrage.domain.feuille.StatutFeuille;
import com.reglementation.arbitrage.domain.port.FeuilleDeMatchRepository;
import com.reglementation.arbitrage.domain.regles.ReglesDuMatch;
import com.reglementation.arbitrage.domain.regles.VersionReglementRef;
import com.reglementation.arbitrage.domain.score.TypeBut;

/** The aggregate reloaded from a real PostgreSQL keeps its state and its rules; skipped without Docker. */
@Testcontainers(disabledWithoutDocker = true)
@DataJpaTest(properties = "eureka.client.enabled=false")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class FeuilleDeMatchPersistenceTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17-alpine");

    static final String ARBITRE = "arbitre-1";
    static final Instant T = Instant.parse("2026-12-19T15:00:00Z");

    @Autowired
    FeuilleDeMatchRepository feuilles;
    @Autowired
    TestEntityManager em;
    @Autowired
    JdbcTemplate jdbc;

    final ReglesDuMatch regles = new ReglesDuMatch(2, 11, 7, 12, 5, false, ReglesDuMatch.Format.COUPE,
            ReglesDuMatch.MethodeDepartage.TIRS_AU_BUT, 0, Set.of("PENALTY"), Set.of("AVERTISSEMENT", "EXCLUSION"),
            2, true);
    final UUID domicile = UUID.randomUUID();
    final UUID exterieur = UUID.randomUUID();
    final List<UUID> dom = joueurs();
    final List<UUID> ext = joueurs();
    final UUID remplacant = UUID.randomUUID();
    UUID id;

    static List<UUID> joueurs() {
        return IntStream.range(0, 11).mapToObj(i -> UUID.randomUUID()).toList();
    }

    @BeforeEach
    void matchEnCours() {
        var f = FeuilleDeMatch.ouvrir(UUID.randomUUID(), UUID.randomUUID(), domicile, exterieur,
                new VersionReglementRef(UUID.randomUUID(), 1), ARBITRE, T);
        id = feuilles.save(f).getId();
        f = recharger();
        f.deposerComposition(domicile, dom, List.of(remplacant), List.of(), dom.get(0), regles, T);
        f.deposerComposition(exterieur, ext, List.of(), List.of(), ext.get(0), regles, T);
        f.donnerCoupEnvoi(ARBITRE, T);
    }

    FeuilleDeMatch recharger() {
        em.flush();
        em.clear();
        return feuilles.findById(id).orElseThrow();
    }

    @Test
    void le_score_est_garde_et_un_but_recharge_peut_etre_annule() {
        var f = recharger();
        var but = f.enregistrerBut(ARBITRE, domicile, dom.get(9), 10, TypeBut.NORMAL, T);
        f.enregistrerBut(ARBITRE, exterieur, ext.get(9), 20, TypeBut.PENALTY, T);

        f = recharger();
        assertThat(List.of(f.scoreDomicile(), f.scoreExterieur())).containsExactly(1, 1);
        f.annulerBut(ARBITRE, but, "Hors-jeu", T);

        f = recharger();
        assertThat(List.of(f.scoreDomicile(), f.scoreExterieur())).containsExactly(0, 1);
    }

    @Test
    void les_feuilles_se_listent_par_statut() {
        em.flush();
        assertThat(feuilles.findTop50ByStatutOrderByOuverteLeDesc(StatutFeuille.EN_COURS))
                .extracting(FeuilleDeMatch::getId).contains(id);
        assertThat(feuilles.findTop50ByStatutOrderByOuverteLeDesc(StatutFeuille.CLOTUREE))
                .extracting(FeuilleDeMatch::getId).doesNotContain(id);
    }

    /** The API builds its answer after the transaction (open-in-view is off). */
    @Test
    void le_score_se_lit_apres_la_transaction() {
        var f = recharger();
        f.enregistrerBut(ARBITRE, domicile, dom.get(9), 10, TypeBut.NORMAL, T);
        f = recharger();
        em.clear(); // detached, as in the controller

        assertThat(List.of(f.scoreDomicile(), f.scoreExterieur(), f.tirsAuButReussis(domicile))).containsExactly(1, 0, 0);
    }

    @Test
    void effectif_et_sanctions_gardent_leurs_regles() {
        var f = recharger();
        f.remplacer(ARBITRE, domicile, dom.get(10), remplacant, 15, regles, T);
        f.appliquerSanction(ARBITRE, domicile, dom.get(2), "AVERTISSEMENT", null, 20, null, regles, T);

        f = recharger();
        f.appliquerSanction(ARBITRE, domicile, dom.get(2), "AVERTISSEMENT", null, 30, null, regles, T);

        var rechargee = recharger();
        assertThat(rechargee.getSanctions()).hasSize(3); // the second caution adds a sending-off
        assertThatThrownBy(() -> rechargee.enregistrerBut(ARBITRE, domicile, dom.get(2), 40, TypeBut.NORMAL, T))
                .isInstanceOf(RegleMetierException.class);
        assertThatThrownBy(() -> rechargee.remplacer(ARBITRE, domicile, dom.get(3), dom.get(10), 41, regles, T))
                .as("a replaced player does not return").isInstanceOf(RegleMetierException.class);
    }

    @Test
    void l_equipe_qui_a_tire_en_premier_reste_la_premiere_apres_rechargement() {
        var f = recharger();
        f.terminerPeriode(ARBITRE, regles, T);
        f.terminerPeriode(ARBITRE, regles, T);
        f.tirerAuBut(ARBITRE, domicile, dom.get(0), true, T);
        f.tirerAuBut(ARBITRE, exterieur, ext.get(0), false, T);
        em.flush();
        // PostgreSQL moves an updated row: without an explicit order, kick 2 now comes back first.
        jdbc.update("update tir_au_but set reussi = reussi where ordre = 1");

        f = recharger();
        f.tirerAuBut(ARBITRE, domicile, dom.get(1), true, T);
        f = recharger();
        f.tirerAuBut(ARBITRE, exterieur, ext.get(1), false, T);
        f.tirerAuBut(ARBITRE, domicile, dom.get(2), true, T);
        f.tirerAuBut(ARBITRE, exterieur, ext.get(2), false, T);

        f = recharger();
        assertThat(f.getStatut()).isEqualTo(StatutFeuille.TERMINEE);
        assertThat(f.tirsAuButReussis(domicile)).isEqualTo(3);
    }
}
