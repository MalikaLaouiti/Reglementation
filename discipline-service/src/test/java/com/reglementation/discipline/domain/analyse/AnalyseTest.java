package com.reglementation.discipline.domain.analyse;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.reglementation.discipline.domain.dossier.TypeDossier;
import com.reglementation.discipline.domain.dossier.TypeEffet;
import com.reglementation.discipline.domain.dossier.Verdict;
import com.reglementation.discipline.domain.regles.Article;

class AnalyseTest {

    static final List<Article> ARTICLES = List.of(
            new Article("Art. 12.1", "Un tacle qui met en danger un adversaire est une faute grossière, punie d'une exclusion."),
            new Article("Art. 31.2", "La commission annule une sanction si une preuve montre une erreur."));

    static PiecesDuDossier pieces(TypeDossier type, String motif, String... defenses) {
        return new PiecesDuDossier(type, 1, motif, List.of(defenses), List.of(),
                List.of("Sanction contestée : carton rouge à la 30e minute (Tacle dangereux)"), ARTICLES);
    }

    static Avis avis(Verdict verdict, TypeEffet effet, String... articles) {
        return new Avis("r", List.of(), List.of(), List.of(articles), verdict, effet, "j", Confiance.ELEVEE);
    }

    static Analyse verifier(Avis avis, TypeDossier type) {
        return Analyse.verifier(avis, pieces(type, "Erreur"), Analyse.Source.IA, "m", null, null);
    }

    @Test
    void un_article_invente_est_ecarte_et_baisse_la_confiance() {
        var a = verifier(avis(Verdict.FONDEE, TypeEffet.ANNULER_SANCTION, "Article 12.1", "Art. 99"), TypeDossier.APPEL_SANCTION);
        assertThat(a.articles()).containsExactly(ARTICLES.get(0));
        assertThat(a.articlesRejetes()).containsExactly("Art. 99");
        assertThat(a.confiance()).isEqualTo(Confiance.FAIBLE);
    }

    @Test
    void la_confiance_est_gardee_quand_tous_les_articles_existent() {
        assertThat(verifier(avis(Verdict.NON_FONDEE, null, "31.2"), TypeDossier.APPEL_SANCTION).confiance())
                .isEqualTo(Confiance.ELEVEE);
    }

    @Test
    void un_effet_interdit_n_est_jamais_suggere() {
        assertThat(verifier(avis(Verdict.FONDEE, TypeEffet.FORFAIT, "12.1"), TypeDossier.APPEL_SANCTION).effet())
                .as("the only possible effect").isEqualTo(TypeEffet.ANNULER_SANCTION);
        assertThat(verifier(avis(Verdict.FONDEE, TypeEffet.ANNULER_SANCTION, "12.1"), TypeDossier.RECLAMATION).effet())
                .as("several are possible: the committee chooses").isNull();
        assertThat(verifier(avis(Verdict.NON_FONDEE, TypeEffet.FORFAIT), TypeDossier.RECLAMATION).effet())
                .isEqualTo(TypeEffet.AUCUN);
    }

    @Test
    void sans_ia_une_preuve_non_contredite_suffit_et_la_confiance_reste_faible() {
        var avecVideo = AvisParRegles.donner(pieces(TypeDossier.APPEL_SANCTION, "La vidéo montre un tacle sur le ballon"));
        assertThat(avecVideo.verdict()).isEqualTo(Verdict.FONDEE);
        assertThat(avecVideo.effet()).isEqualTo(TypeEffet.ANNULER_SANCTION);
        assertThat(avecVideo.confiance()).isEqualTo(Confiance.FAIBLE);

        assertThat(AvisParRegles.donner(pieces(TypeDossier.APPEL_SANCTION, "C'est injuste")).verdict())
                .isEqualTo(Verdict.NON_FONDEE);
        assertThat(AvisParRegles.donner(pieces(TypeDossier.APPEL_SANCTION, "La vidéo le montre", "Un témoin dit le contraire"))
                .verdict()).isEqualTo(Verdict.NON_FONDEE);
    }
}
