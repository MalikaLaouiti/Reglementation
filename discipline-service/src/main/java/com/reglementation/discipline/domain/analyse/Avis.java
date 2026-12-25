package com.reglementation.discipline.domain.analyse;

import java.util.List;

import com.reglementation.discipline.domain.dossier.TypeEffet;
import com.reglementation.discipline.domain.dossier.Verdict;

/** An adviser's opinion, before any check. The committee alone decides. */
public record Avis(String resume, List<String> pour, List<String> contre, List<String> articles, Verdict verdict,
                   TypeEffet effet, String justification, Confiance confiance) {

    public Avis {
        pour = pour == null ? List.of() : List.copyOf(pour);
        contre = contre == null ? List.of() : List.copyOf(contre);
        articles = articles == null ? List.of() : List.copyOf(articles);
    }
}
