package com.reglementation.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Events in, emails out, on real PostgreSQL; skipped without Docker. The listeners are called directly, without Kafka. */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = {"spring.kafka.listener.auto-startup=false", "spring.kafka.admin.auto-create=false"})
class NotificationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17-alpine");

    @MockitoBean
    JavaMailSender mail;
    @Autowired
    ContactsListener contacts;
    @Autowired
    DisciplineListener discipline;

    final UUID joueur = UUID.randomUUID();
    final UUID equipe = UUID.randomUUID();

    @Test
    void joueur_exclu_recoit_un_seul_email_meme_si_l_evenement_arrive_deux_fois() throws Exception {
        contact(joueur.toString(), "joueur@exemple.test");
        var evenement = suspension();

        discipline.on(evenement);
        discipline.on(evenement);

        var envoye = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mail, times(1)).send(envoye.capture());
        assertThat(envoye.getValue().getTo()).containsExactly("joueur@exemple.test");
        assertThat(envoye.getValue().getText()).contains("1 match", "carton rouge");
    }

    @Test
    void entraineur_du_club_deposant_recoit_la_decision() throws Exception {
        contact("coach", "coach@exemple.test");
        contacts.on(evenement("EntraineurAffecte", "{\"entraineurId\":\"coach\",\"equipeId\":\"%s\"}".formatted(equipe)));

        discipline.on(evenement("DecisionRendue", """
                {"equipeDeposanteId":"%s","verdict":"NON_FONDEE","definitive":false,"motif":"Faute confirmée"}"""
                .formatted(equipe)));

        var envoye = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mail).send(envoye.capture());
        assertThat(envoye.getValue().getTo()).containsExactly("coach@exemple.test");
        assertThat(envoye.getValue().getText()).contains("refusée", "faire appel");
    }

    @Test
    void sans_contact_connu_rien_n_est_envoye() throws Exception {
        discipline.on(suspension());
        verify(mail, never()).send(any(SimpleMailMessage.class));
    }

    private void contact(String personneId, String email) throws Exception {
        contacts.on(evenement("ContactMisAJour", "{\"personneId\":\"%s\",\"email\":\"%s\"}".formatted(personneId, email)));
    }

    private String suspension() {
        return evenement("SuspensionPrononcee",
                "{\"personneId\":\"%s\",\"motif\":\"EXCLUSION\",\"matchsPrononces\":1}".formatted(joueur));
    }

    private static String evenement(String type, String payload) {
        return "{\"eventId\":\"%s\",\"type\":\"%s\",\"schemaVersion\":1,\"payload\":%s}"
                .formatted(UUID.randomUUID(), type, payload);
    }
}
