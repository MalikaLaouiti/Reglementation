package com.reglementation.arbitrage.domain.event;

import java.time.Instant;
import java.util.UUID;

/** A foul and its game decision (Law 12). Schema: contracts/arbitrage.evenements.v1/FauteSifflee.v1. */
public record FauteSifflee(UUID aggregateId, UUID matchId, UUID fauteId, UUID equipeId, UUID auteurId, int minute,
                           String codeDecision, boolean avantage, Instant occurredAt) implements DomainEvent {
}
