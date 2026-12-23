package com.reglementation.arbitrage.domain.event;

import java.time.Instant;
import java.util.UUID;

/** A substitution: the entering player has now taken part in the match. Schema: contracts/arbitrage.evenements.v1/RemplacementEffectue.v1. */
public record RemplacementEffectue(UUID aggregateId, UUID matchId, UUID equipeId, UUID sortantId, UUID entrantId, int minute, Instant occurredAt) implements DomainEvent {
}
