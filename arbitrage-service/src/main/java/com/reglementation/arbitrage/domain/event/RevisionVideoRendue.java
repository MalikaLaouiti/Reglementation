package com.reglementation.arbitrage.domain.event;

import java.time.Instant;
import java.util.UUID;

/** The referee's final decision after a VAR review. Schema: contracts/arbitrage.evenements.v1/RevisionVideoRendue.v1. */
public record RevisionVideoRendue(UUID aggregateId, UUID matchId, UUID revisionId, String typeRevision, UUID cibleId, String decision, Instant occurredAt) implements DomainEvent {
}
