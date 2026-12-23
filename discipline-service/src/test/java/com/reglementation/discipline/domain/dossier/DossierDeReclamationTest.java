package com.reglementation.discipline.domain.dossier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.reglementation.discipline.domain.commun.EtatInvalideException;
import com.reglementation.discipline.domain.commun.RegleMetierException;
import com.reglementation.discipline.domain.event.DecisionRendue;
import com.reglementation.discipline.domain.event.ReclamationDeposee;
import com.reglementation.discipline.domain.event.SanctionAnnuleeParDecision;
import com.reglementation.discipline.domain.match.MatchJoue;
import com.reglementation.discipline.domain.regles.VersionReglementRef;

class DossierDeReclamationTest {

    static final Instant T = Instant.parse("2026-12-20T18:00:00Z");
    static final Instant LIMITE = T.plusSeconds(3600);
    static final UUID CLUB = UUID.randomUUID();
    static final UUID ADVERSAIRE = UUID.randomUUID();
    static final MatchJoue MATCH = new MatchJoue(UUID.randomUUID(), UUID.randomUUID(), CLUB, ADVERSAIRE,
            new VersionReglementRef(UUID.randomUUID(), 1), T.minusSeconds(7200), T);

    static DossierDeReclamation depose(RoleDeposant role, TypeDossier type, TypeCible cible, Instant le) {
        return DossierDeReclamation.deposer(new Deposant("u1", role, CLUB), MATCH, type,
                new CibleContestee(cible, UUID.randomUUID()), "motif", LIMITE, le);
    }

    static DossierDeReclamation instruit(TypeDossier type, TypeCible cible) {
        var d = depose(RoleDeposant.ENTRAINEUR, type, cible, T);
        d.instruire();
        return d;
    }

    static void decider(DossierDeReclamation d, Verdict verdict, EffetDecide effet) {
        d.decider(verdict, effet, "motif", "commission", MATCH, LIMITE, T);
    }

    @Test
    void appel_fonde_annule_la_sanction_et_clot_le_dossier() {
        var d = instruit(TypeDossier.APPEL_SANCTION, TypeCible.SANCTION);
        decider(d, Verdict.FONDEE, new EffetDecide(TypeEffet.ANNULER_SANCTION, null, null, null));
        assertThat(d.getStatut()).isEqualTo(StatutDossier.CLOS);
        assertThat(d.pullEvents()).hasExactlyElementsOfTypes(ReclamationDeposee.class, DecisionRendue.class,
                SanctionAnnuleeParDecision.class);
    }

    @Test
    void depot_hors_delai_ou_hors_role_est_refuse() {
        assertThatThrownBy(() -> depose(RoleDeposant.ENTRAINEUR, TypeDossier.RECLAMATION, TypeCible.MATCH, LIMITE))
                .isInstanceOf(RegleMetierException.class).hasMessageContaining("délai");
        assertThatThrownBy(() -> depose(RoleDeposant.JOUEUR, TypeDossier.APPEL_SANCTION, TypeCible.SANCTION, T))
                .isInstanceOf(RegleMetierException.class);
    }

    @Test
    void pas_de_decision_sans_instruction() {
        var d = depose(RoleDeposant.ENTRAINEUR, TypeDossier.RECLAMATION, TypeCible.MATCH, T);
        assertThatThrownBy(() -> decider(d, Verdict.NON_FONDEE, EffetDecide.AUCUN))
                .isInstanceOf(EtatInvalideException.class);
    }

    @Test
    void l_effet_depend_du_type_de_dossier_et_du_verdict() {
        var technique = instruit(TypeDossier.RESERVE_TECHNIQUE, TypeCible.RESERVE);
        var forfait = new EffetDecide(TypeEffet.FORFAIT, ADVERSAIRE, null, null);
        assertThatThrownBy(() -> decider(technique, Verdict.FONDEE, forfait)).isInstanceOf(RegleMetierException.class);
        assertThatThrownBy(() -> decider(technique, Verdict.FONDEE, EffetDecide.AUCUN))
                .isInstanceOf(RegleMetierException.class);

        var qualification = instruit(TypeDossier.RESERVE_QUALIFICATION, TypeCible.RESERVE);
        assertThatThrownBy(() -> decider(qualification, Verdict.NON_FONDEE, forfait))
                .isInstanceOf(RegleMetierException.class);
        assertThatThrownBy(() -> decider(qualification, Verdict.FONDEE,
                new EffetDecide(TypeEffet.FORFAIT, CLUB, null, null))).isInstanceOf(RegleMetierException.class);
        decider(qualification, Verdict.FONDEE, forfait);
        assertThat(qualification.getStatut()).isEqualTo(StatutDossier.CLOS);
    }

    @Test
    void un_refus_ouvre_un_seul_appel() {
        var d = instruit(TypeDossier.RECLAMATION, TypeCible.MATCH);
        decider(d, Verdict.NON_FONDEE, EffetDecide.AUCUN);
        assertThat(d.getStatut()).isEqualTo(StatutDossier.DECIDE);
        assertThatThrownBy(() -> d.faireAppel(ADVERSAIRE, T)).isInstanceOf(RegleMetierException.class);
        assertThatThrownBy(() -> d.faireAppel(CLUB, LIMITE)).isInstanceOf(RegleMetierException.class);

        d.faireAppel(CLUB, T);
        d.instruire();
        decider(d, Verdict.NON_FONDEE, EffetDecide.AUCUN);
        assertThat(d.getDecisions()).extracting(Decision::instance).containsExactly(1, 2);
        assertThat(d.getStatut()).isEqualTo(StatutDossier.CLOS);
        assertThatThrownBy(() -> d.faireAppel(CLUB, T)).isInstanceOf(EtatInvalideException.class);
    }

    @Test
    void seule_l_equipe_adverse_se_defend() {
        var d = depose(RoleDeposant.ENTRAINEUR, TypeDossier.RECLAMATION, TypeCible.MATCH, T);
        assertThatThrownBy(() -> d.defendre(CLUB, "u1", "texte", MATCH, T)).isInstanceOf(RegleMetierException.class);
        d.defendre(ADVERSAIRE, "u2", "texte", MATCH, T);
        assertThat(d.getDefenses()).hasSize(1);
    }
}
