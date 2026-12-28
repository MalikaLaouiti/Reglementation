package com.reglementation.discipline.domain.port;

import java.util.List;
import java.util.Optional;

import com.reglementation.discipline.domain.regles.Article;
import com.reglementation.discipline.domain.regles.ReglesDisciplinaires;
import com.reglementation.discipline.domain.regles.VersionReglementRef;

/** Local copy of the published rule versions (fed by VersionReglementPubliee). */
public interface ReglesLocales {

    Optional<ReglesDisciplinaires> pour(VersionReglementRef version);

    /** The written articles of this version; empty when it has none. */
    List<Article> articles(VersionReglementRef version);
}
