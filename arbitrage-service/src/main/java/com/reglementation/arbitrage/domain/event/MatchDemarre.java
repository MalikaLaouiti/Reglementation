package com.reglementation.arbitrage.domain.event;

import java.time.Instant;
import java.util.UUID;

/** Kick-off given. Publishes the rule version pinned for this match (README G-16). Schema: contracts/arbitrage.evenements.v1/MatchDemarre.v1. */
public record MatchDemarre(UUID aggregateId, UUID matchId, UUID competitionId, UUID equipeDomicileId, UUID equipeExterieurId,
                           UUID reglementId, int versionReglement, String arbitreId, Instant occurredAt) implements DomainEvent {
}
