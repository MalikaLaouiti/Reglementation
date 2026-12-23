package com.reglementation.discipline.domain.match;

import java.util.UUID;

/** Local copy of a reserve written on the match sheet. It has no effect until the club confirms it. */
public record ReserveDeMatch(UUID reserveId, UUID matchId, UUID equipeId, boolean technique) {
}
