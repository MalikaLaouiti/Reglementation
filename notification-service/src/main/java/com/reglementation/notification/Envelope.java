package com.reglementation.notification;

import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.JsonNode;

/** The fields used here. Full schema: contracts/envelope.schema.json. */
@JsonIgnoreProperties(ignoreUnknown = true)
record Envelope(UUID eventId, String type, JsonNode payload) {
}
