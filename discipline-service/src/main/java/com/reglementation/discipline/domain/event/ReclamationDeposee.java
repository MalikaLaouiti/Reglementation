package com.reglementation.discipline.domain.event;

import java.time.Instant;
import java.util.UUID;

/** A dossier is filed, or appealed (instance 2). The claim's text stays in this service. Schema: contracts/discipline.evenements.v1/ReclamationDeposee.v1. */
public record ReclamationDeposee(UUID aggregateId, UUID matchId, UUID competitionId, String typeDossier, int instance,
        String roleDeposant, UUID equipeDeposanteId, String cibleType, UUID cibleId,
        Instant occurredAt) implements DomainEvent {
}
