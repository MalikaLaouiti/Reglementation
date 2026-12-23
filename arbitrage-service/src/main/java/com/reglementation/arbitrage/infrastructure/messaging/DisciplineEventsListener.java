package com.reglementation.arbitrage.infrastructure.messaging;

import java.util.UUID;

import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.reglementation.arbitrage.application.CloturerMatch;
import com.reglementation.arbitrage.infrastructure.persistence.JdbcSuspensionsEnCours;

/**
 * Suspensions and appeal decisions from discipline-service. One suspension's events share a key (the match of its
 * sanction), so its end never arrives before its start.
 */
@Component
public class DisciplineEventsListener {

    record SuspensionPrononceeV1(UUID competitionId, UUID personneId) {
    }

    record SanctionAnnuleeParDecisionV1(UUID matchId, UUID sanctionId, String motif) {
    }

    private final ObjectMapper json;
    private final TraitementIdempotent idempotent;
    private final JdbcSuspensionsEnCours suspensions;
    private final CloturerMatch feuilles;

    DisciplineEventsListener(ObjectMapper json, TraitementIdempotent idempotent, JdbcSuspensionsEnCours suspensions,
                             CloturerMatch feuilles) {
        this.json = json;
        this.idempotent = idempotent;
        this.suspensions = suspensions;
        this.feuilles = feuilles;
    }

    @KafkaListener(topics = "${app.kafka.discipline-topic}")
    @Transactional
    public void on(String message) throws JsonProcessingException {
        var env = json.readValue(message, Envelope.class);
        idempotent.traiter("arbitrage.discipline-events", env, () -> {
            switch (env.type()) {
                case "SuspensionPrononcee" -> {
                    var p = json.treeToValue(env.payload(), SuspensionPrononceeV1.class);
                    suspensions.ajouter(env.aggregateId(), p.competitionId(), p.personneId());
                }
                case "SuspensionPurgee", "SuspensionAnnulee" -> suspensions.retirer(env.aggregateId());
                case "SanctionAnnuleeParDecision" -> {
                    var p = json.treeToValue(env.payload(), SanctionAnnuleeParDecisionV1.class);
                    feuilles.annulerSanctionSurDecision(p.matchId(), p.sanctionId(), p.motif());
                }
                default -> { } // not used here
            }
        });
    }
}
