package com.reglementation.reglement.domain.event;

import java.time.Instant;
import java.util.UUID;

public interface DomainEvent {

    UUID aggregateId();

    UUID matchId();

    Instant occurredAt();

    default int schemaVersion() {
        return 1;
    }

    default String type() {
        return getClass().getSimpleName();
    }

    /** Kafka key: matchId keeps one match's events in order. */
    default String key() {
        return String.valueOf(matchId());
    }
}
