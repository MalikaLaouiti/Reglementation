package com.reglementation.discipline.infrastructure.messaging;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.reglementation.discipline.application.MessageContext;

/** At-least-once delivery: an event already handled by this consumer is skipped, in the listener's transaction. */
@Component
class TraitementIdempotent {

    @FunctionalInterface
    interface Effet {
        void appliquer() throws JsonProcessingException;
    }

    private final JdbcTemplate jdbc;

    TraitementIdempotent(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    void traiter(String consumer, Envelope env, Effet effet) throws JsonProcessingException {
        int nouveau = jdbc.update(
                "insert into processed_event (event_id, consumer) values (?, ?) on conflict do nothing",
                env.eventId(), consumer);
        if (nouveau == 0) return;
        MessageContext.set(new MessageContext.Ctx(env.correlationId(), env.eventId(), env.actorId()));
        try {
            effet.appliquer();
        } finally {
            MessageContext.clear();
        }
    }
}
