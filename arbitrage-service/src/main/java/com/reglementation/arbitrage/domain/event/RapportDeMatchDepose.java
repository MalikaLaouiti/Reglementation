package com.reglementation.arbitrage.domain.event;

import java.time.Instant;
import java.util.UUID;

/** The referee's report, which can open a disciplinary dossier. Schema: contracts/arbitrage.evenements.v1/RapportDeMatchDepose.v1. */
public record RapportDeMatchDepose(UUID aggregateId, UUID matchId, UUID competitionId, String texte, Instant occurredAt) implements DomainEvent {
}
