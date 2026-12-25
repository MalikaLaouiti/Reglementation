package com.reglementation.arbitrage.infrastructure.messaging;

import java.util.UUID;

import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.reglementation.arbitrage.infrastructure.persistence.JdbcEffectifsEquipes;

/**
 * Licences and team staff from the platform Players service.
 * ponytail: assumed event names and payloads (LicenceValidee, LicenceRetiree, EntraineurAffecte, EquipeNommee);
 * adapt here once the Players contract is agreed (README G-02).
 */
@Component
public class JoueursEventsListener {

    /** The name and the shirt number are optional. */
    record LicenceV1(UUID joueurId, UUID equipeId, String nom, Integer numero) {
    }

    record EquipeNommeeV1(UUID equipeId, String nom) {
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
        idempotent.traiter("arbitrage.joueurs-events", env, () -> {
            switch (env.type()) {
                case "LicenceValidee" -> {
                    var p = json.treeToValue(env.payload(), LicenceV1.class);
                    effectifs.licencier(p.joueurId(), p.equipeId(), p.nom(), p.numero());
                }
                case "LicenceRetiree" -> {
                    var p = json.treeToValue(env.payload(), LicenceV1.class);
                    effectifs.retirerLicence(p.joueurId(), p.equipeId());
                }
                case "EntraineurAffecte" -> {
                    var p = json.treeToValue(env.payload(), EntraineurAffecteV1.class);
                    effectifs.affecterEntraineur(p.entraineurId(), p.equipeId());
                }
                case "EquipeNommee" -> {
                    var p = json.treeToValue(env.payload(), EquipeNommeeV1.class);
                    effectifs.nommerEquipe(p.equipeId(), p.nom());
                }
                default -> { } // not used here
            }
        });
    }
}
