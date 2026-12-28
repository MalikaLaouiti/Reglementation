package com.reglementation.discipline.domain.match;

import java.util.UUID;

/** Local copy of a sanction the referee gave. Arbitrage owns it; Discipline derives suspensions from it. */
public record SanctionDeMatch(UUID sanctionId, UUID matchId, UUID competitionId, UUID equipeId, UUID personneId,
                              String code, Integer minute, String motif) {

    public static final String AVERTISSEMENT = "AVERTISSEMENT";
    public static final String EXCLUSION = "EXCLUSION";

    /** In words, for the committee: "carton rouge à la 30e minute (Tacle dangereux)". */
    public String libelle() {
        var carton = switch (code) {
            case AVERTISSEMENT -> "carton jaune";
            case EXCLUSION -> "carton rouge";
            default -> code;
        };
        return carton + (minute == null ? "" : " à la " + minute + "e minute")
                + (motif == null || motif.isBlank() ? "" : " (" + motif + ")");
    }
}
