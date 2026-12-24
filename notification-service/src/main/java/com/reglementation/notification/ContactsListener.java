package com.reglementation.notification;

import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Emails and coaches from the platform Players service. Upserts: the same event twice changes nothing.
 * ponytail: ContactMisAJour is an assumed event; adapt here once the Players contract is agreed (G-02).
 */
@Component
class ContactsListener {

    private final ObjectMapper json;
    private final JdbcTemplate jdbc;

    ContactsListener(ObjectMapper json, JdbcTemplate jdbc) {
        this.json = json;
        this.jdbc = jdbc;
    }

    @KafkaListener(topics = "${app.kafka.joueurs-topic}")
    public void on(String message) throws JsonProcessingException {
        var env = json.readValue(message, Envelope.class);
        var p = env.payload();
        switch (env.type()) {
            case "ContactMisAJour" -> jdbc.update("""
                    insert into contact (personne_id, email) values (?, ?)
                    on conflict (personne_id) do update set email = excluded.email""",
                    p.required("personneId").asText(), p.required("email").asText());
            case "EntraineurAffecte" -> jdbc.update(
                    "insert into encadrement (entraineur_id, equipe_id) values (?, ?) on conflict do nothing",
                    p.required("entraineurId").asText(), UUID.fromString(p.required("equipeId").asText()));
            default -> { } // not used here
        }
    }
}
