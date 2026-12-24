package com.reglementation.notification;

import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * One email per event. A red card is announced by its suspension only, so the player gets one email, not two.
 */
@Component
class DisciplineListener {

    private static final Logger log = LoggerFactory.getLogger(DisciplineListener.class);

    private final ObjectMapper json;
    private final JdbcTemplate jdbc;
    private final JavaMailSender mail;
    private final String expediteur;
    private final String administration;

    DisciplineListener(ObjectMapper json, JdbcTemplate jdbc, JavaMailSender mail,
                       @Value("${app.expediteur}") String expediteur,
                       @Value("${app.administration}") String administration) {
        this.json = json;
        this.jdbc = jdbc;
        this.mail = mail;
        this.expediteur = expediteur;
        this.administration = administration;
    }

    @KafkaListener(topics = "${app.kafka.discipline-topic}")
    @Transactional
    public void on(String message) throws JsonProcessingException {
        var env = json.readValue(message, Envelope.class);
        var p = env.payload();
        switch (env.type()) {
            case "SuspensionPrononcee" -> notifier(env, joueur(p), "Vous êtes suspendu(e)",
                    "Vous êtes suspendu(e) pour %d match(s). Motif : %s."
                            .formatted(p.required("matchsPrononces").asInt(), motif(p)));
            case "SuspensionAnnulee" -> notifier(env, joueur(p), "Votre suspension est annulée",
                    "Vous pouvez de nouveau jouer, sauf autre suspension en cours. Motif : " + motif(p));
            case "ReclamationDeposee" -> { // a new dossier, or an appeal (second instance)
                boolean appel = p.required("instance").asInt() == 2;
                notifier(env, List.of(administration), appel ? "Appel à traiter" : "Nouveau dossier à traiter",
                        "Dossier %s (%s), à instruire."
                                .formatted(p.required("aggregateId").asText(), typeDossier(p)));
            }
            case "DecisionRendue" -> {
                if (!p.hasNonNull("equipeDeposanteId")) return; // opened by the referee's report: no club filed it
                notifier(env, entraineurs(p), "Décision sur votre réclamation", "Votre réclamation est %s. Motif : %s%s"
                        .formatted(verdict(p), motif(p), p.required("definitive").asBoolean()
                                ? "\nCette décision est définitive." : "\nVous pouvez faire appel."));
            }
            default -> { } // nobody to tell
        }
    }

    /**
     * The mail goes last: if it fails, the log row is rolled back and Kafka delivers the event again.
     * ponytail: a crash between the send and the commit sends the mail twice; SMTP cannot join the transaction.
     */
    private void notifier(Envelope env, List<String> emails, String sujet, String texte) {
        int nouveau = jdbc.update("""
                insert into notification (event_id, type, destinataires, sujet, texte) values (?, ?, ?, ?, ?)
                on conflict do nothing""", env.eventId(), env.type(), String.join(", ", emails), sujet, texte);
        if (nouveau == 0) return; // already handled
        if (emails.isEmpty()) {
            log.warn("No contact known for event {} ({}): nothing sent", env.eventId(), env.type());
            return;
        }
        var m = new SimpleMailMessage();
        m.setFrom(expediteur);
        m.setTo(emails.toArray(String[]::new));
        m.setSubject(sujet);
        m.setText(texte);
        mail.send(m);
    }

    private List<String> joueur(JsonNode p) {
        return jdbc.queryForList("select email from contact where personne_id = ?", String.class,
                p.required("personneId").asText());
    }

    private List<String> entraineurs(JsonNode p) {
        return jdbc.queryForList("""
                select distinct c.email from contact c join encadrement e on e.entraineur_id = c.personne_id
                where e.equipe_id = ?""", String.class, UUID.fromString(p.required("equipeDeposanteId").asText()));
    }

    private static String motif(JsonNode p) {
        var motif = p.required("motif").asText();
        return switch (motif) { // codes of SuspensionPrononcee; the other events carry free text
            case "EXCLUSION" -> "carton rouge";
            case "CUMUL_AVERTISSEMENTS" -> "cumul de cartons jaunes";
            case "DECISION" -> "décision de la commission de discipline";
            default -> motif;
        };
    }

    private static String typeDossier(JsonNode p) {
        var type = p.required("typeDossier").asText();
        return switch (type) {
            case "APPEL_SANCTION" -> "sanction contestée";
            case "RECLAMATION" -> "réclamation";
            case "RESERVE_QUALIFICATION", "RESERVE_TECHNIQUE" -> "réserve confirmée";
            case "RAPPORT_ARBITRE" -> "rapport de l'arbitre";
            default -> type;
        };
    }

    private static String verdict(JsonNode p) {
        var verdict = p.required("verdict").asText();
        return switch (verdict) {
            case "FONDEE" -> "acceptée";
            case "NON_FONDEE" -> "refusée";
            case "IRRECEVABLE" -> "irrecevable";
            default -> verdict;
        };
    }
}
