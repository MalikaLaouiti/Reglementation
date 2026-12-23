package com.reglementation.discipline.domain.match;

import java.util.UUID;

/** Local copy of a sanction the referee gave. Arbitrage owns it; Discipline derives suspensions from it. */
public record SanctionDeMatch(UUID sanctionId, UUID matchId, UUID competitionId, UUID equipeId, UUID personneId,
                              String code) {

    public static final String AVERTISSEMENT = "AVERTISSEMENT";
    public static final String EXCLUSION = "EXCLUSION";
}
