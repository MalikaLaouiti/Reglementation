package com.reglementation.discipline.domain.event;

import java.time.Instant;
import java.util.UUID;

/** A person must miss the next matches of their team in this competition. matchId is the match of the sanction, so one suspension's events stay in order. Schema: contracts/discipline.evenements.v1/SuspensionPrononcee.v1. */
public record SuspensionPrononcee(UUID aggregateId, UUID matchId, UUID competitionId, UUID equipeId, UUID personneId,
        String motif, int matchsPrononces, Instant occurredAt) implements DomainEvent {
}
