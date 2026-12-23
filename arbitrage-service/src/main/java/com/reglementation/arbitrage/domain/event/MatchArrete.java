package com.reglementation.arbitrage.domain.event;

import java.time.Instant;
import java.util.UUID;

/** The match cannot go on (fewer players than the minimum, abandonment). Discipline decides the result. Schema: contracts/arbitrage.evenements.v1/MatchArrete.v1. */
public record MatchArrete(UUID aggregateId, UUID matchId, String motif, UUID equipeEnCauseId, Instant occurredAt) implements DomainEvent {
}
