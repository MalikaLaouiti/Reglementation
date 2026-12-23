package com.reglementation.discipline.infrastructure.messaging;

import java.util.List;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.reglementation.discipline.application.MessageContext;
import com.reglementation.discipline.domain.event.DomainEvent;
import com.reglementation.discipline.domain.port.EventPublisher;

/** Writes events to the outbox table, in the caller's transaction. Never sends to Kafka directly. */
@Component
class OutboxEventPublisher implements EventPublisher {

    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    private final String topic;
    private final String producer;

    OutboxEventPublisher(JdbcTemplate jdbc, ObjectMapper json,
                         @Value("${app.kafka.topic}") String topic,
                         @Value("${spring.application.name}") String producer) {
        this.jdbc = jdbc;
        this.json = json;
        this.topic = topic;
        this.producer = producer;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY) // fails fast outside the use case transaction
    public void publish(List<DomainEvent> events) {
        var ctx = MessageContext.current();
        for (var e : events) {
            var envelope = new Envelope(UUID.randomUUID(), e.type(), e.schemaVersion(), e.occurredAt(), producer,
                    e.aggregateId(), e.matchId(), ctx.correlationId(), ctx.causationId(), ctx.actorId(),
                    json.valueToTree(e));
            try {
                jdbc.update("insert into outbox (id, topic, message_key, payload) values (?, ?, ?, ?::jsonb)",
                        envelope.eventId(), topic, e.key(), json.writeValueAsString(envelope));
            } catch (JsonProcessingException ex) {
                throw new IllegalStateException("Event not serialisable: " + e.type(), ex);
            }
        }
    }
}
