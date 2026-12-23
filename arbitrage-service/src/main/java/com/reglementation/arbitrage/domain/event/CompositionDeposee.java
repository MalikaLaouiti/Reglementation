package com.reglementation.arbitrage.domain.event;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** A team sheet as filed before kick-off: only these people may take part. Schema: contracts/arbitrage.evenements.v1/CompositionDeposee.v1. */
public record CompositionDeposee(UUID aggregateId, UUID matchId, UUID equipeId, List<UUID> titulaires, List<UUID> remplacants,
                                 List<UUID> officiels, UUID capitaineId, Instant occurredAt) implements DomainEvent {
}
