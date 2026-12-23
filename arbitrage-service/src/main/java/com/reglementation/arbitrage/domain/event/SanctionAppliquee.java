package com.reglementation.arbitrage.domain.event;

import java.time.Instant;
import java.util.UUID;

/** A caution or a sending-off decided by the referee. Discipline derives suspensions from it. Schema: contracts/arbitrage.evenements.v1/SanctionAppliquee.v1. */
public record SanctionAppliquee(UUID aggregateId, UUID matchId, UUID competitionId, UUID sanctionId, UUID equipeId,
                                UUID personneId, String codeSanction, UUID fauteId, int minute, String motif, Instant occurredAt) implements DomainEvent {
}
