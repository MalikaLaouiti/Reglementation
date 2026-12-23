package com.reglementation.discipline.domain.event;

import java.time.Instant;
import java.util.UUID;

/** An appeal cancelled a sanction: arbitrage-service corrects its sheet. Schema: contracts/discipline.evenements.v1/SanctionAnnuleeParDecision.v1. */
public record SanctionAnnuleeParDecision(UUID aggregateId, UUID matchId, UUID competitionId, UUID sanctionId, String motif,
        Instant occurredAt) implements DomainEvent {
}
