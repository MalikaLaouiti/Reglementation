package com.reglementation.reglement.domain.port;

import java.util.List;

import com.reglementation.reglement.domain.event.DomainEvent;

public interface EventPublisher {

    /** Must run inside the use case transaction (outbox). */
    void publish(List<DomainEvent> events);
}
