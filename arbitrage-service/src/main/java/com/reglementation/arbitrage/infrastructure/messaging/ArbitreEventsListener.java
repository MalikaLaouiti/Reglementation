package com.reglementation.arbitrage.infrastructure.messaging;

import java.util.UUID;

import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.reglementation.arbitrage.domain.port.DesignationsArbitres;

/**
 * Feeds the referee assignment projection from the platform Arbitre service.
 * ponytail: assumes the platform uses our envelope and an ArbitreDesigne {matchId, arbitreId} payload;
 * adapt here once its contract is agreed (README G-02, G-31).
 */
@Component
public class ArbitreEventsListener {

    record ArbitreDesigneV1(UUID matchId, String arbitreId) {
    }

    private final ObjectMapper json;
    private final TraitementIdempotent idempotent;
    private final DesignationsArbitres designations;

    ArbitreEventsListener(ObjectMapper json, TraitementIdempotent idempotent, DesignationsArbitres designations) {
        this.json = json;
        this.idempotent = idempotent;
        this.designations = designations;
    }

    @KafkaListener(topics = "${app.kafka.platform.arbitre-topic}")
    @Transactional
    public void on(String message) throws JsonProcessingException {
        var env = json.readValue(message, Envelope.class);
        idempotent.traiter("arbitrage.arbitre-events", env, () -> {
            if ("ArbitreDesigne".equals(env.type())) {
                var p = json.treeToValue(env.payload(), ArbitreDesigneV1.class);
                designations.enregistrer(p.matchId(), p.arbitreId(), env.occurredAt());
            }
        });
    }
}
