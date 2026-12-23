package com.reglementation.discipline.domain.event;

import java.time.Instant;
import java.util.UUID;

public interface DomainEvent {

    UUID aggregateId();

    UUID matchId();

    Instant occurredAt();

    default int schemaVersion() {
        return 1;
    }

    /** Event name in the envelope. Never name a record component "type": it would replace this. */
    default String type() {
        return getClass().getSimpleName();
    }

    /** Kafka key: matchId keeps one match's events in order. */
    default String key() {
        return String.valueOf(matchId());
    }
}
