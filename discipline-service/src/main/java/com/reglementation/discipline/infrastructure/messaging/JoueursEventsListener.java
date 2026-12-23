package com.reglementation.discipline.infrastructure.messaging;

import java.util.UUID;

import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.reglementation.discipline.infrastructure.persistence.JdbcEffectifsEquipes;

/**
 * Licences and team staff from the platform Players service.
 * ponytail: assumed event names and payloads (LicenceValidee, LicenceRetiree, EntraineurAffecte);
 * adapt here once the Players contract is agreed (README G-02).
 */
@Component
public class JoueursEventsListener {

    record LicenceV1(UUID joueurId, UUID equipeId) {
    }

    record EntraineurAffecteV1(String entraineurId, UUID equipeId) {
    }

    private final ObjectMapper json;
    private final TraitementIdempotent idempotent;
    private final JdbcEffectifsEquipes effectifs;

    JoueursEventsListener(ObjectMapper json, TraitementIdempotent idempotent, JdbcEffectifsEquipes effectifs) {
        this.json = json;
        this.idempotent = idempotent;
        this.effectifs = effectifs;
    }

    @KafkaListener(topics = "${app.kafka.platform.joueurs-topic}")
    @Transactional
    public void on(String message) throws JsonProcessingException {
        var env = json.readValue(message, Envelope.class);
        idempotent.traiter("discipline.joueurs-events", env, () -> {
            switch (env.type()) {
                case "LicenceValidee" -> {
                    var p = json.treeToValue(env.payload(), LicenceV1.class);
                    effectifs.licencier(p.joueurId(), p.equipeId());
                }
                case "LicenceRetiree" -> {
                    var p = json.treeToValue(env.payload(), LicenceV1.class);
                    effectifs.retirerLicence(p.joueurId(), p.equipeId());
                }
                case "EntraineurAffecte" -> {
                    var p = json.treeToValue(env.payload(), EntraineurAffecteV1.class);
                    effectifs.affecterEntraineur(p.entraineurId(), p.equipeId());
                }
                default -> { } // not used here
            }
        });
    }
}
