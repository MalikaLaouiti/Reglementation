package com.reglementation.arbitrage.domain.event;

import java.time.Instant;
import java.util.UUID;

/** A goal awarded by the referee. Carries the score after it. Schema: contracts/arbitrage.evenements.v1/ButEnregistre.v1. */
public record ButEnregistre(UUID aggregateId, UUID matchId, UUID butId, UUID equipeCrediteeId, UUID buteurId,
                            int minute, String typeBut, String phase, int scoreDomicile, int scoreExterieur,
                            Instant occurredAt) implements DomainEvent {
}
