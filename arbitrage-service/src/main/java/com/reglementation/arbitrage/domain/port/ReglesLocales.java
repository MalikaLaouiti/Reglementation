package com.reglementation.arbitrage.domain.port;

import java.util.Optional;

import com.reglementation.arbitrage.domain.regles.ReglesDuMatch;
import com.reglementation.arbitrage.domain.regles.VersionReglementRef;

/** Local copy of the published rule versions (fed by VersionReglementPubliee). */
public interface ReglesLocales {

    Optional<ReglesDuMatch> pour(VersionReglementRef version);
}
