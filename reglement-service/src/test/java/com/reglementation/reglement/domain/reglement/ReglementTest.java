package com.reglementation.reglement.domain.reglement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.LocalDate;

import org.junit.jupiter.api.Test;

import com.reglementation.reglement.domain.commun.EtatInvalideException;
import com.reglementation.reglement.domain.commun.RegleMetierException;
import com.reglementation.reglement.domain.contenu.ContenuReglement;
import com.reglementation.reglement.domain.contenu.ContenuReglement.Departage;
import com.reglementation.reglement.domain.contenu.ContenuReglement.Format;
import com.reglementation.reglement.domain.contenu.ContenuReglement.MethodeDepartage;
import com.reglementation.reglement.domain.contenu.Football;
import com.reglementation.reglement.domain.event.VersionReglementPubliee;

class ReglementTest {

    static final LocalDate DEBUT_SAISON = LocalDate.of(2027, 8, 1);
    static final Instant MAINTENANT = Instant.parse("2026-12-20T10:00:00Z");

    final Reglement ligue = Reglement.creer("Ligue régionale U19", "FOOTBALL");

    @Test
    void publier_un_brouillon_coherent_annonce_tout_son_contenu() {
        int numero = ligue.creerBrouillon(DEBUT_SAISON, Football.championnat()).getNumero();

        ligue.publier(numero, MAINTENANT);

        assertThat(ligue.version(1).getStatut()).isEqualTo(StatutVersion.PUBLIEE);
        assertThat(ligue.pullEvents()).singleElement().isInstanceOfSatisfying(VersionReglementPubliee.class, e -> {
            assertThat(e.version()).isEqualTo(1);
            assertThat(e.key()).isEqualTo(ligue.getId() + ":1");
            assertThat(e.contenu()).isEqualTo(Football.championnat());
        });
    }

    @Test
    void une_version_publiee_ne_change_plus() {
        ligue.creerBrouillon(DEBUT_SAISON, Football.championnat());
        ligue.publier(1, MAINTENANT);

        assertThatThrownBy(() -> ligue.modifierBrouillon(1, DEBUT_SAISON, Football.coupe()))
                .isInstanceOf(EtatInvalideException.class);
        assertThatThrownBy(() -> ligue.publier(1, MAINTENANT)).isInstanceOf(EtatInvalideException.class);
    }

    @Test
    void publier_la_version_suivante_archive_la_precedente() {
        ligue.creerBrouillon(DEBUT_SAISON, Football.championnat());
        ligue.publier(1, MAINTENANT);
        ligue.creerBrouillon(DEBUT_SAISON.plusYears(1), Football.championnat());

        ligue.publier(2, MAINTENANT);

        assertThat(ligue.version(1).getStatut()).isEqualTo(StatutVersion.ARCHIVEE);
        assertThat(ligue.version(2).getStatut()).isEqualTo(StatutVersion.PUBLIEE);
    }

    @Test
    void un_seul_brouillon_a_la_fois() {
        ligue.creerBrouillon(DEBUT_SAISON, Football.championnat());

        assertThatThrownBy(() -> ligue.creerBrouillon(DEBUT_SAISON, Football.championnat()))
                .isInstanceOf(EtatInvalideException.class);
    }

    @Test
    void un_championnat_ne_peut_pas_prevoir_de_prolongation() {
        ligue.creerBrouillon(DEBUT_SAISON, Football.contenu(Format.CHAMPIONNAT,
                new Departage(MethodeDepartage.PROLONGATION_PUIS_TIRS_AU_BUT, 2, 15)));

        assertThatThrownBy(() -> ligue.publier(1, MAINTENANT))
                .isInstanceOf(RegleMetierException.class).hasMessageContaining("championnat");
        assertThat(ligue.pullEvents()).isEmpty();
    }

    @Test
    void une_coupe_doit_designer_un_vainqueur() {
        ligue.creerBrouillon(DEBUT_SAISON, Football.contenu(Format.COUPE, new Departage(MethodeDepartage.AUCUNE, 0, 0)));

        assertThatThrownBy(() -> ligue.publier(1, MAINTENANT))
                .isInstanceOf(RegleMetierException.class).hasMessageContaining("vainqueur");
    }

    @Test
    void la_coupe_de_reference_est_coherente() {
        assertThat(Football.coupe().incoherences()).isEmpty();
    }

    @Test
    void le_bareme_ne_cite_que_des_sanctions_du_catalogue() {
        var c = Football.championnat();
        var incoherent = new ContenuReglement(c.structure(), c.modeleScore(), c.format(), c.departage(),
                c.decisionsDeJeu(), c.sanctions(), c.avertissementsPourExclusion(),
                java.util.List.of(new ContenuReglement.LigneBareme("CARTON_BLEU", "inconnu", 1)),
                c.cumulAvertissements(), c.varUtilisee(), c.scoreForfait(), c.delais(), c.regles());

        assertThat(incoherent.incoherences()).anyMatch(m -> m.contains("CARTON_BLEU"));
    }
}
