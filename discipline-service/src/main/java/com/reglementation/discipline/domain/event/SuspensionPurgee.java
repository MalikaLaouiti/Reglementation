package com.reglementation.discipline.domain.event;

import java.time.Instant;
import java.util.UUID;

/** All matches are served: the person can play again. matchId is the match of the sanction, so one suspension's events stay in order. Schema: contracts/discipline.evenements.v1/SuspensionPurgee.v1. */
public record SuspensionPurgee(UUID aggregateId, UUID matchId, UUID competitionId, UUID equipeId, UUID personneId,
        UUID dernierMatchId, Instant occurredAt) implements DomainEvent {
}
