package com.reglementation.discipline.infrastructure.messaging;

import java.time.Instant;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;

/** Every message on every topic. Schema: contracts/envelope.schema.json. */
public record Envelope(UUID eventId, String type, int schemaVersion, Instant occurredAt, String producer,
                       UUID aggregateId, UUID matchId, UUID correlationId, UUID causationId,
                       String actorId, JsonNode payload) {
}
