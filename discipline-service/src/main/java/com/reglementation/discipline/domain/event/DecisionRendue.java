package com.reglementation.discipline.domain.event;

import java.time.Instant;
import java.util.UUID;

/** The committee decided. When definitive is false, the club may still appeal. Schema: contracts/discipline.evenements.v1/DecisionRendue.v1. */
public record DecisionRendue(UUID aggregateId, UUID matchId, UUID competitionId, String typeDossier, int instance,
        String verdict, String effet, boolean definitive, String cibleType, UUID cibleId, UUID equipeDeposanteId,
        UUID equipeSanctionneeId, UUID personneId, Integer matchsSuspension, String motif,
        Instant occurredAt) implements DomainEvent {
}
