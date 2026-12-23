package com.reglementation.arbitrage.domain.feuille;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import com.reglementation.arbitrage.domain.commun.AccesRefuseException;
import com.reglementation.arbitrage.domain.commun.EtatInvalideException;
import com.reglementation.arbitrage.domain.commun.RegleMetierException;
import com.reglementation.arbitrage.domain.deroulement.Phase;
import com.reglementation.arbitrage.domain.event.ButAnnule;
import com.reglementation.arbitrage.domain.event.CompositionDeposee;
import com.reglementation.arbitrage.domain.event.DomainEvent;
import com.reglementation.arbitrage.domain.event.FeuilleDeMatchCloturee;
import com.reglementation.arbitrage.domain.event.MatchArrete;
import com.reglementation.arbitrage.domain.event.MatchDemarre;
import com.reglementation.arbitrage.domain.event.PeriodeTerminee;
import com.reglementation.arbitrage.domain.event.ReserveFormulee;
import com.reglementation.arbitrage.domain.event.RevisionVideoRendue;
import com.reglementation.arbitrage.domain.event.SanctionAnnulee;
import com.reglementation.arbitrage.domain.event.SanctionAppliquee;
import com.reglementation.arbitrage.domain.regles.ReglesDuMatch;
import com.reglementation.arbitrage.domain.regles.VersionReglementRef;
import com.reglementation.arbitrage.domain.reserve.TypeReserve;
import com.reglementation.arbitrage.domain.score.TypeBut;
import com.reglementation.arbitrage.domain.video.DecisionRevision;
import com.reglementation.arbitrage.domain.video.TypeRevision;

/** Each test is a real football situation (IFAB Laws of the Game), with a typical competition's values. */
class FeuilleDeMatchTest {

    static final Instant T = Instant.parse("2026-12-20T15:00:00Z");
    static final String ARBITRE = "arbitre-1";

    static ReglesDuMatch football(ReglesDuMatch.Format format, boolean var) {
        return new ReglesDuMatch(2, 11, 7, 12, 5, false, format,
                format == ReglesDuMatch.Format.COUPE ? ReglesDuMatch.MethodeDepartage.PROLONGATION_PUIS_TIRS_AU_BUT
                        : ReglesDuMatch.MethodeDepartage.AUCUNE,
                2, Set.of("COUP_FRANC_DIRECT", "COUP_FRANC_INDIRECT", "PENALTY"),
                Set.of("AVERTISSEMENT", "EXCLUSION"), 2, var);
    }

    final ReglesDuMatch championnat = football(ReglesDuMatch.Format.CHAMPIONNAT, true);
    final ReglesDuMatch coupe = football(ReglesDuMatch.Format.COUPE, true);

    final UUID domicile = UUID.randomUUID();
    final UUID exterieur = UUID.randomUUID();
    final List<UUID> titulairesDom = joueurs(11);
    final List<UUID> remplacantsDom = joueurs(7);
    final List<UUID> titulairesExt = joueurs(11);
    final List<UUID> remplacantsExt = joueurs(7);
    final UUID entraineurDom = UUID.randomUUID();
    final UUID capitaineDom = titulairesDom.get(0);
    final UUID capitaineExt = titulairesExt.get(0);

    static List<UUID> joueurs(int n) {
        return IntStream.range(0, n).mapToObj(i -> UUID.randomUUID()).toList();
    }

    FeuilleDeMatch feuillePreparee(ReglesDuMatch regles) {
        var f = FeuilleDeMatch.ouvrir(UUID.randomUUID(), UUID.randomUUID(), domicile, exterieur,
                new VersionReglementRef(UUID.randomUUID(), 1), ARBITRE, T);
        f.deposerComposition(domicile, titulairesDom, remplacantsDom, List.of(entraineurDom), capitaineDom, regles, T);
        f.deposerComposition(exterieur, titulairesExt, remplacantsExt, List.of(), capitaineExt, regles, T);
        return f;
    }

    FeuilleDeMatch matchEnCours(ReglesDuMatch regles) {
        var f = feuillePreparee(regles);
        f.donnerCoupEnvoi(ARBITRE, T);
        f.pullEvents();
        return f;
    }

    static <E extends DomainEvent> List<E> events(FeuilleDeMatch f, Class<E> type) {
        return f.pullEvents().stream().filter(type::isInstance).map(type::cast).toList();
    }

    @Nested
    class AvantLeMatch {

        @Test
        void la_composition_est_publiee_pour_les_autres_services() {
            var f = feuillePreparee(championnat);
            assertThat(events(f, CompositionDeposee.class)).hasSize(2);
        }

        @Test
        void moins_de_sept_titulaires_refuse() {
            var f = FeuilleDeMatch.ouvrir(UUID.randomUUID(), UUID.randomUUID(), domicile, exterieur,
                    new VersionReglementRef(UUID.randomUUID(), 1), ARBITRE, T);
            assertThatThrownBy(() -> f.deposerComposition(domicile, joueurs(6), List.of(), List.of(),
                    titulairesDom.get(0), championnat, T)).isInstanceOf(RegleMetierException.class);
        }

        @Test
        void le_capitaine_est_un_titulaire() {
            var f = FeuilleDeMatch.ouvrir(UUID.randomUUID(), UUID.randomUUID(), domicile, exterieur,
                    new VersionReglementRef(UUID.randomUUID(), 1), ARBITRE, T);
            assertThatThrownBy(() -> f.deposerComposition(domicile, titulairesDom, remplacantsDom, List.of(),
                    remplacantsDom.get(0), championnat, T)).hasMessageContaining("capitaine");
        }

        @Test
        void un_joueur_ne_figure_pas_dans_les_deux_equipes() {
            var f = FeuilleDeMatch.ouvrir(UUID.randomUUID(), UUID.randomUUID(), domicile, exterieur,
                    new VersionReglementRef(UUID.randomUUID(), 1), ARBITRE, T);
            f.deposerComposition(domicile, titulairesDom, List.of(), List.of(), capitaineDom, championnat, T);
            var avecUnAdversaire = new ArrayList<>(titulairesExt);
            avecUnAdversaire.set(5, titulairesDom.get(5));
            assertThatThrownBy(() -> f.deposerComposition(exterieur, avecUnAdversaire, List.of(), List.of(),
                    capitaineExt, championnat, T)).isInstanceOf(RegleMetierException.class);
        }

        @Test
        void pas_de_coup_envoi_sans_les_deux_compositions() {
            var f = FeuilleDeMatch.ouvrir(UUID.randomUUID(), UUID.randomUUID(), domicile, exterieur,
                    new VersionReglementRef(UUID.randomUUID(), 1), ARBITRE, T);
            f.deposerComposition(domicile, titulairesDom, List.of(), List.of(), capitaineDom, championnat, T);
            assertThatThrownBy(() -> f.donnerCoupEnvoi(ARBITRE, T)).isInstanceOf(RegleMetierException.class);
        }

        @Test
        void coup_envoi_annonce_la_version_du_reglement() {
            var f = feuillePreparee(championnat);
            f.pullEvents();
            f.donnerCoupEnvoi(ARBITRE, T);
            assertThat(f.getStatut()).isEqualTo(StatutFeuille.EN_COURS);
            assertThat(events(f, MatchDemarre.class)).singleElement()
                    .satisfies(e -> assertThat(e.versionReglement()).isEqualTo(1));
        }

        @Test
        void seul_l_arbitre_designe_tient_la_feuille() {
            var f = feuillePreparee(championnat);
            assertThatThrownBy(() -> f.donnerCoupEnvoi("arbitre-2", T)).isInstanceOf(AccesRefuseException.class);
        }

        @Test
        void le_coup_envoi_ne_se_donne_qu_une_fois() {
            var f = matchEnCours(championnat);
            assertThatThrownBy(() -> f.donnerCoupEnvoi(ARBITRE, T)).isInstanceOf(EtatInvalideException.class);
        }
    }

    @Nested
    class Discipline {

        @Test
        void une_faute_n_entraine_pas_de_sanction_automatique() {
            var f = matchEnCours(championnat);
            f.signalerFaute(ARBITRE, domicile, titulairesDom.get(3), 12, "COUP_FRANC_DIRECT", false, null, championnat, T);
            assertThat(events(f, SanctionAppliquee.class)).isEmpty();
        }

        @Test
        void deuxieme_avertissement_entraine_une_exclusion() {
            var f = matchEnCours(championnat);
            var joueur = titulairesDom.get(4);
            f.appliquerSanction(ARBITRE, domicile, joueur, "AVERTISSEMENT", null, 20, "Jeu dangereux", championnat, T);
            f.appliquerSanction(ARBITRE, domicile, joueur, "AVERTISSEMENT", null, 60, "Anti-jeu", championnat, T);

            assertThat(events(f, SanctionAppliquee.class)).extracting(SanctionAppliquee::codeSanction)
                    .containsExactly("AVERTISSEMENT", "AVERTISSEMENT", "EXCLUSION");
        }

        @Test
        void joueur_exclu_ne_peut_pas_etre_remplace() {
            var f = matchEnCours(championnat);
            var exclu = titulairesDom.get(4);
            f.appliquerSanction(ARBITRE, domicile, exclu, "EXCLUSION", null, 30, "Brutalité", championnat, T);

            assertThatThrownBy(() -> f.remplacer(ARBITRE, domicile, exclu, remplacantsDom.get(0), 31, championnat, T))
                    .isInstanceOf(RegleMetierException.class);
        }

        @Test
        void un_exclu_ne_recoit_plus_de_fait() {
            var f = matchEnCours(championnat);
            var exclu = titulairesDom.get(4);
            f.appliquerSanction(ARBITRE, domicile, exclu, "EXCLUSION", null, 30, null, championnat, T);
            assertThatThrownBy(() -> f.signalerFaute(ARBITRE, domicile, exclu, 35, "COUP_FRANC_DIRECT", false,
                    null, championnat, T)).hasMessageContaining("exclue");
        }

        @Test
        void un_officiel_d_equipe_peut_etre_sanctionne() {
            var f = matchEnCours(championnat);
            f.appliquerSanction(ARBITRE, domicile, entraineurDom, "EXCLUSION", null, 50, "Propos injurieux", championnat, T);
            assertThat(f.getStatut()).isEqualTo(StatutFeuille.EN_COURS);
        }

        @Test
        void une_sanction_hors_reglement_est_refusee() {
            var f = matchEnCours(championnat);
            assertThatThrownBy(() -> f.appliquerSanction(ARBITRE, domicile, titulairesDom.get(1), "CARTON_BLEU",
                    null, 10, null, championnat, T)).isInstanceOf(RegleMetierException.class);
        }

        @Test
        void moins_de_sept_joueurs_arrete_le_match() {
            var f = matchEnCours(championnat);
            for (int i = 1; i <= 5; i++) {
                f.appliquerSanction(ARBITRE, domicile, titulairesDom.get(i), "EXCLUSION", null, 40 + i, null, championnat, T);
            }
            assertThat(events(f, MatchArrete.class)).singleElement()
                    .satisfies(e -> assertThat(e.equipeEnCauseId()).isEqualTo(domicile));
            assertThat(f.getStatut()).isEqualTo(StatutFeuille.TERMINEE);
            assertThat(f.getMotifFin()).isEqualTo(MotifFin.ARRET);
        }
    }

    @Nested
    class Remplacements {

        @Test
        void un_joueur_remplace_ne_revient_pas() {
            var f = matchEnCours(championnat);
            f.remplacer(ARBITRE, domicile, titulairesDom.get(2), remplacantsDom.get(0), 55, championnat, T);
            f.remplacer(ARBITRE, domicile, remplacantsDom.get(0), remplacantsDom.get(1), 70, championnat, T);
            assertThatThrownBy(() -> f.remplacer(ARBITRE, domicile, remplacantsDom.get(1), titulairesDom.get(2), 80,
                    championnat, T)).hasMessageContaining("revenir");
        }

        @Test
        void pas_plus_que_le_maximum_de_remplacements() {
            var f = matchEnCours(championnat);
            for (int i = 0; i < 5; i++) {
                f.remplacer(ARBITRE, domicile, titulairesDom.get(i + 1), remplacantsDom.get(i), 60 + i, championnat, T);
            }
            assertThatThrownBy(() -> f.remplacer(ARBITRE, domicile, titulairesDom.get(7), remplacantsDom.get(5), 80,
                    championnat, T)).hasMessageContaining("maximum");
        }
    }

    @Nested
    class FinDuMatch {

        @Test
        void match_de_championnat_se_termine_apres_le_temps_reglementaire() {
            var f = matchEnCours(championnat);
            f.terminerPeriode(ARBITRE, championnat, T);
            f.terminerPeriode(ARBITRE, championnat, T);

            assertThat(f.getStatut()).isEqualTo(StatutFeuille.TERMINEE);
            assertThat(events(f, PeriodeTerminee.class)).extracting(PeriodeTerminee::finDePhase).containsExactly(false, true);
        }

        @Test
        void match_de_coupe_avec_un_vainqueur_se_termine_apres_le_temps_reglementaire() {
            var f = matchEnCours(coupe);
            f.enregistrerBut(ARBITRE, domicile, titulairesDom.get(9), 30, TypeBut.NORMAL, T);
            f.terminerPeriode(ARBITRE, coupe, T);
            f.terminerPeriode(ARBITRE, coupe, T);

            assertThat(f.getStatut()).isEqualTo(StatutFeuille.TERMINEE);
            f.cloturer(ARBITRE, capitaineDom, capitaineExt, T);
            assertThat(events(f, FeuilleDeMatchCloturee.class)).singleElement()
                    .satisfies(e -> assertThat(e.vainqueurId()).isEqualTo(domicile));
        }

        @Test
        void coupe_nul_prolongation_puis_tirs_au_but_2_2_4_3() {
            var f = matchEnCours(coupe);
            f.enregistrerBut(ARBITRE, domicile, titulairesDom.get(9), 10, TypeBut.NORMAL, T);
            f.enregistrerBut(ARBITRE, exterieur, titulairesExt.get(9), 20, TypeBut.PENALTY, T);
            f.terminerPeriode(ARBITRE, coupe, T);
            f.terminerPeriode(ARBITRE, coupe, T);
            assertThat(f.getPhase()).isEqualTo(Phase.PROLONGATION);
            f.enregistrerBut(ARBITRE, exterieur, titulairesDom.get(4), 100, TypeBut.CONTRE_SON_CAMP, T);
            f.enregistrerBut(ARBITRE, domicile, titulairesDom.get(9), 110, TypeBut.NORMAL, T);
            f.terminerPeriode(ARBITRE, coupe, T);
            f.terminerPeriode(ARBITRE, coupe, T);
            assertThat(f.getPhase()).isEqualTo(Phase.TIRS_AU_BUT);
            assertThatThrownBy(() -> f.enregistrerBut(ARBITRE, domicile, titulairesDom.get(9), 121, TypeBut.NORMAL, T))
                    .isInstanceOf(EtatInvalideException.class);

            // dom: ✓ ✓ ✓ ✓ ✗  ext: ✓ ✓ ✗ ✓ ✗ -> 4-3 after five each
            boolean[] dom = {true, true, true, true, false}, ext = {true, true, false, true, false};
            for (int i = 0; i < 5; i++) {
                f.tirerAuBut(ARBITRE, domicile, titulairesDom.get(i), dom[i], T);
                if (f.getStatut() == StatutFeuille.TERMINEE) break;
                f.tirerAuBut(ARBITRE, exterieur, titulairesExt.get(i), ext[i], T);
            }

            assertThat(f.getStatut()).isEqualTo(StatutFeuille.TERMINEE);
            f.cloturer(ARBITRE, capitaineDom, capitaineExt, T);
            assertThat(events(f, FeuilleDeMatchCloturee.class)).singleElement().satisfies(e -> {
                assertThat(e.scoreDomicile()).isEqualTo(2);
                assertThat(e.scoreExterieur()).isEqualTo(2);
                assertThat(e.tirsAuButDomicile()).isEqualTo(4);
                assertThat(e.tirsAuButExterieur()).isEqualTo(3);
                assertThat(e.vainqueurId()).isEqualTo(domicile);
            });
        }

        @Test
        void la_seance_s_arrete_quand_une_equipe_ne_peut_plus_rattraper() {
            var f = matchEnCours(coupe);
            for (int i = 0; i < 4; i++) f.terminerPeriode(ARBITRE, coupe, T);
            // dom 3/3, ext 0/3: ext cannot reach 3 with 2 kicks left
            for (int i = 0; i < 3; i++) {
                f.tirerAuBut(ARBITRE, domicile, titulairesDom.get(i), true, T);
                f.tirerAuBut(ARBITRE, exterieur, titulairesExt.get(i), false, T);
            }
            assertThat(f.getStatut()).isEqualTo(StatutFeuille.TERMINEE);
        }

        @Test
        void les_equipes_tirent_a_tour_de_role() {
            var f = matchEnCours(coupe);
            for (int i = 0; i < 4; i++) f.terminerPeriode(ARBITRE, coupe, T);
            f.tirerAuBut(ARBITRE, domicile, titulairesDom.get(0), true, T);
            assertThatThrownBy(() -> f.tirerAuBut(ARBITRE, domicile, titulairesDom.get(1), true, T))
                    .isInstanceOf(RegleMetierException.class);
        }

        @Test
        void pas_de_but_apres_la_fin_du_match() {
            var f = matchEnCours(championnat);
            f.terminerPeriode(ARBITRE, championnat, T);
            f.terminerPeriode(ARBITRE, championnat, T);
            assertThatThrownBy(() -> f.enregistrerBut(ARBITRE, domicile, titulairesDom.get(9), 95, TypeBut.NORMAL, T))
                    .isInstanceOf(EtatInvalideException.class);
        }

        @Test
        void un_remplacant_sur_le_banc_ne_marque_pas() {
            var f = matchEnCours(championnat);
            assertThatThrownBy(() -> f.enregistrerBut(ARBITRE, domicile, remplacantsDom.get(0), 10, TypeBut.NORMAL, T))
                    .isInstanceOf(RegleMetierException.class);
        }

        @Test
        void la_feuille_est_signee_par_les_capitaines_inscrits() {
            var f = matchEnCours(championnat);
            f.terminerPeriode(ARBITRE, championnat, T);
            f.terminerPeriode(ARBITRE, championnat, T);

            assertThatThrownBy(() -> f.cloturer(ARBITRE, titulairesDom.get(3), capitaineExt, T))
                    .isInstanceOf(RegleMetierException.class);
            f.cloturer(ARBITRE, capitaineDom, capitaineExt, T);
            assertThat(events(f, FeuilleDeMatchCloturee.class)).hasSize(1);
        }

        @Test
        void pas_de_cloture_pendant_le_match() {
            var f = matchEnCours(championnat);
            assertThatThrownBy(() -> f.cloturer(ARBITRE, capitaineDom, capitaineExt, T))
                    .isInstanceOf(EtatInvalideException.class);
        }

        @Test
        void un_seul_rapport_apres_le_match() {
            var f = matchEnCours(championnat);
            assertThatThrownBy(() -> f.deposerRapport(ARBITRE, "RAS", T)).isInstanceOf(EtatInvalideException.class);
            f.arreter(ARBITRE, "Orage", null, T);
            f.deposerRapport(ARBITRE, "Match arrêté à la 30e pour orage", T);
            assertThatThrownBy(() -> f.deposerRapport(ARBITRE, "bis", T)).isInstanceOf(EtatInvalideException.class);
        }
    }

    @Nested
    class DecisionDisciplinaire {

        @Test
        void un_appel_accepte_annule_le_rouge_sur_la_feuille_cloturee() {
            var f = matchEnCours(championnat);
            var rouge = f.appliquerSanction(ARBITRE, domicile, titulairesDom.get(3), "EXCLUSION", null, 20, null,
                    championnat, T);
            assertThatThrownBy(() -> f.annulerSanctionSurDecision(rouge, "Appel accepté", T))
                    .as("during the match only the referee decides").isInstanceOf(EtatInvalideException.class);
            f.terminerPeriode(ARBITRE, championnat, T);
            f.terminerPeriode(ARBITRE, championnat, T);
            f.cloturer(ARBITRE, capitaineDom, capitaineExt, T);
            f.pullEvents();

            f.annulerSanctionSurDecision(rouge, "Appel accepté", T);

            assertThat(events(f, SanctionAnnulee.class)).singleElement()
                    .satisfies(e -> assertThat(e.sanctionId()).isEqualTo(rouge));
            assertThat(f.getSanctions()).allMatch(s -> s.isAnnulee());
            assertThat(f.getStatut()).isEqualTo(StatutFeuille.CLOTUREE);
        }
    }

    @Nested
    class ReservesEtVar {

        @Test
        void la_reserve_du_capitaine_vise_l_equipe_adverse() {
            var f = feuillePreparee(championnat);
            f.pullEvents();
            f.formulerReserve(ARBITRE, TypeReserve.QUALIFICATION_PARTICIPATION, capitaineDom,
                    "Le numéro 9 adverse n'est pas qualifié", null, T);
            assertThat(events(f, ReserveFormulee.class)).singleElement()
                    .satisfies(e -> assertThat(e.equipeViseeId()).isEqualTo(exterieur));
        }

        @Test
        void reserve_technique_seulement_pendant_le_match() {
            var f = feuillePreparee(championnat);
            assertThatThrownBy(() -> f.formulerReserve(ARBITRE, TypeReserve.TECHNIQUE, capitaineDom, "x", null, T))
                    .isInstanceOf(EtatInvalideException.class);
        }

        @Test
        void seul_un_capitaine_formule_une_reserve() {
            var f = matchEnCours(championnat);
            assertThatThrownBy(() -> f.formulerReserve(ARBITRE, TypeReserve.TECHNIQUE, titulairesDom.get(5), "x", 30, T))
                    .isInstanceOf(RegleMetierException.class);
        }

        @Test
        void pas_de_var_si_la_competition_ne_l_utilise_pas() {
            var sansVar = football(ReglesDuMatch.Format.CHAMPIONNAT, false);
            var f = matchEnCours(sansVar);
            assertThatThrownBy(() -> f.demanderRevisionVideo(ARBITRE, TypeRevision.BUT, null, 30, sansVar))
                    .hasMessageContaining("VAR");
        }

        @Test
        void but_refuse_apres_var_le_score_revient_en_arriere() {
            var f = matchEnCours(championnat);
            var but = f.enregistrerBut(ARBITRE, domicile, titulairesDom.get(9), 40, TypeBut.NORMAL, T);
            var revision = f.demanderRevisionVideo(ARBITRE, TypeRevision.BUT, but, 40, championnat);
            f.pullEvents();

            f.deciderApresRevision(ARBITRE, revision, DecisionRevision.INFIRMEE, T);

            assertThat(f.scoreDomicile()).isZero();
            assertThat(events(f, ButAnnule.class)).singleElement()
                    .satisfies(e -> assertThat(e.scoreDomicile()).isZero());
        }

        @Test
        void carton_rouge_infirme_apres_var_le_joueur_reste_sur_le_terrain() {
            var f = matchEnCours(championnat);
            var joueur = titulairesDom.get(6);
            var rouge = f.appliquerSanction(ARBITRE, domicile, joueur, "EXCLUSION", null, 33, null, championnat, T);
            var revision = f.demanderRevisionVideo(ARBITRE, TypeRevision.CARTON_ROUGE_DIRECT, rouge, 34, championnat);
            f.pullEvents();

            f.deciderApresRevision(ARBITRE, revision, DecisionRevision.INFIRMEE, T);

            var evenements = f.pullEvents();
            assertThat(evenements).hasAtLeastOneElementOfType(RevisionVideoRendue.class)
                    .hasAtLeastOneElementOfType(SanctionAnnulee.class);
            assertThat(f.getInscriptions()).filteredOn(i -> i.getPersonneId().equals(joueur))
                    .singleElement().satisfies(i -> {
                        assertThat(i.isExclu()).isFalse();
                        assertThat(i.isSurTerrain()).isTrue();
                    });
        }
    }
}
