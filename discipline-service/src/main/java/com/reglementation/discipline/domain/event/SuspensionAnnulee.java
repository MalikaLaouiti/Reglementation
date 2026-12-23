package com.reglementation.discipline.domain.event;

import java.time.Instant;
import java.util.UUID;

/** The sanction behind it was cancelled: the person can play again. matchId is the match of the sanction, so one suspension's events stay in order. Schema: contracts/discipline.evenements.v1/SuspensionAnnulee.v1. */
public record SuspensionAnnulee(UUID aggregateId, UUID matchId, UUID competitionId, UUID equipeId, UUID personneId,
        String motif, Instant occurredAt) implements DomainEvent {
}
