package com.reglementation.discipline.domain.port;

import java.util.List;

import com.reglementation.discipline.domain.event.DomainEvent;

public interface EventPublisher {

    /** Must run inside the use case transaction (outbox). */
    void publish(List<DomainEvent> events);
}
