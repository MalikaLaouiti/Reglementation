package com.reglementation.discipline.domain.commun;

import java.util.ArrayList;
import java.util.List;

import com.reglementation.discipline.domain.event.DomainEvent;

/** Collects the events an aggregate records; the use case publishes them through the outbox. */
public abstract class AggregateRoot {

    private final List<DomainEvent> events = new ArrayList<>(); // not persisted: plain superclass

    protected void record(DomainEvent event) {
        events.add(event);
    }

    public List<DomainEvent> pullEvents() {
        var out = List.copyOf(events);
        events.clear();
        return out;
    }
}
