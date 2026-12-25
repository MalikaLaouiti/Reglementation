package com.reglementation.discipline.domain.analyse;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.UUID;

import com.reglementation.discipline.domain.dossier.TypeEffet;
import com.reglementation.discipline.domain.dossier.Verdict;
import com.reglementation.discipline.domain.regles.Article;

/**
 * An opinion after the checks: each cited article exists in the rule version of the match, and the effect is one this
 * kind of dossier allows. personneId is the sanctioned person, for the screen; it is never sent to an adviser.
 */
public record Analyse(Source source, String modele, String avertissement, String resume, List<String> pour,
                      List<String> contre, List<String> faits, List<Article> articles, List<String> articlesRejetes,
                      Verdict verdict, TypeEffet effet, String justification, Confiance confiance, UUID personneId) {

    public enum Source { IA, REGLES }

    public static Analyse verifier(Avis avis, PiecesDuDossier pieces, Source source, String modele,
                                   String avertissement, UUID personneId) {
        var retenus = new LinkedHashSet<Article>();
        var rejetes = new ArrayList<String>();
        for (var cite : avis.articles()) {
            pieces.articles().stream().filter(a -> cle(a.article()).equals(cle(cite))).findFirst()
                    .ifPresentOrElse(retenus::add, () -> rejetes.add(cite));
        }
        var confiance = retenus.isEmpty() || !rejetes.isEmpty() || avis.confiance() == null
                ? Confiance.FAIBLE : avis.confiance();
        return new Analyse(source, modele, avertissement, avis.resume(), avis.pour(), avis.contre(), pieces.faits(),
                List.copyOf(retenus), List.copyOf(rejetes), avis.verdict(), effet(avis, pieces), avis.justification(),
                confiance, personneId);
    }

    /** Null when an upheld claim has several possible effects and the adviser gave none of them: the committee chooses. */
    private static TypeEffet effet(Avis avis, PiecesDuDossier pieces) {
        if (avis.verdict() != Verdict.FONDEE) return TypeEffet.AUCUN;
        var possibles = pieces.effetsPossibles();
        if (avis.effet() != null && possibles.contains(avis.effet())) return avis.effet();
        return possibles.size() == 1 ? possibles.iterator().next() : null;
    }

    /** "Article 12.1", "Art. 12.1" and "12.1" are the same article. */
    private static String cle(String article) {
        return article == null ? "" : article.toLowerCase().replaceFirst("^\\s*(article|art\\.?)\\s*", "").strip();
    }
}
