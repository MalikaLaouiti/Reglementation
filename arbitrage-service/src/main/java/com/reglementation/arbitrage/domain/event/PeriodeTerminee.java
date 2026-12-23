package com.reglementation.arbitrage.domain.event;

import java.time.Instant;
import java.util.UUID;

/** End of a period. finDePhase on the last period of regulation time or of extra time. Schema: contracts/arbitrage.evenements.v1/PeriodeTerminee.v1. */
public record PeriodeTerminee(UUID aggregateId, UUID matchId, String phase, int periode, boolean finDePhase, Instant occurredAt) implements DomainEvent {
}
