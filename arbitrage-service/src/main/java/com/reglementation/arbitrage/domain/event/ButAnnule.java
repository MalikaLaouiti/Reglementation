package com.reglementation.arbitrage.domain.event;

import java.time.Instant;
import java.util.UUID;

/** A goal cancelled before the restart or after a VAR review. Schema: contracts/arbitrage.evenements.v1/ButAnnule.v1. */
public record ButAnnule(UUID aggregateId, UUID matchId, UUID butId, String motif, int scoreDomicile,
                        int scoreExterieur, Instant occurredAt) implements DomainEvent {
}
