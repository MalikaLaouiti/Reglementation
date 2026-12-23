package com.reglementation.arbitrage.domain.event;

import java.time.Instant;
import java.util.UUID;

/** A captain's reserve written on the sheet; the club must confirm it within the regulation deadline. Schema: contracts/arbitrage.evenements.v1/ReserveFormulee.v1. */
public record ReserveFormulee(UUID aggregateId, UUID matchId, UUID reserveId, String typeReserve, UUID capitaineId, UUID equipeId,
                              UUID equipeViseeId, String texte, Integer minute, Instant occurredAt) implements DomainEvent {
}
