package com.reglementation.discipline.infrastructure.messaging;

import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.reglementation.discipline.infrastructure.persistence.JdbcReglesLocales;

/** Keeps a local copy of every published rule version (Conformist to reglement-service's published language). */
@Component
public class ReglementEventsListener {

    private final ObjectMapper json;
    private final TraitementIdempotent idempotent;
    private final JdbcReglesLocales regles;

    ReglementEventsListener(ObjectMapper json, TraitementIdempotent idempotent, JdbcReglesLocales regles) {
        this.json = json;
        this.idempotent = idempotent;
        this.regles = regles;
    }

    @KafkaListener(topics = "${app.kafka.reglement-topic}")
    @Transactional
    public void on(String message) throws JsonProcessingException {
        var env = json.readValue(message, Envelope.class);
        idempotent.traiter("discipline.reglement-events", env, () -> {
            if ("VersionReglementPubliee".equals(env.type())) {
                var p = env.payload();
                regles.enregistrer(env.aggregateId(), p.path("version").asInt(), p.path("contenu"));
            }
        });
    }
}
