package com.reglementation.discipline.domain.analyse;

import java.util.List;
import java.util.Set;

import com.reglementation.discipline.domain.dossier.TypeDossier;
import com.reglementation.discipline.domain.dossier.TypeEffet;
import com.reglementation.discipline.domain.regles.Article;

/** What an adviser reads. No name and no id: only the texts, the facts and the rules of the match. */
public record PiecesDuDossier(TypeDossier type, int instance, String motif, List<String> defenses,
                              List<String> decisionsPrecedentes, List<String> faits, List<Article> articles) {

    public Set<TypeEffet> effetsPossibles() {
        return type.effets();
    }
}
