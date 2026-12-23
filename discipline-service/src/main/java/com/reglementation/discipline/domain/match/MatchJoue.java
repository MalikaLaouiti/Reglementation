package com.reglementation.discipline.domain.match;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import com.reglementation.discipline.domain.regles.VersionReglementRef;

/** Local copy of a match that kicked off, with the rule version it is judged by. clotureeLe is null until the sheet is closed. */
public record MatchJoue(UUID matchId, UUID competitionId, UUID equipeDomicileId, UUID equipeExterieurId,
                        VersionReglementRef versionReglement, Instant demarreLe, Instant clotureeLe) {

    public Set<UUID> equipes() {
        return Set.of(equipeDomicileId, equipeExterieurId);
    }

    public UUID adversaireDe(UUID equipeId) {
        return equipeId.equals(equipeDomicileId) ? equipeExterieurId : equipeDomicileId;
    }
}
