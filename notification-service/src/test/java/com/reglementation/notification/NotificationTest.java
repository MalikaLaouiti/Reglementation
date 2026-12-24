package com.reglementation.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Events in, emails out, on real PostgreSQL; skipped without Docker. The listeners are called directly, without Kafka. */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = {"eureka.client.enabled=false", "spring.kafka.listener.auto-startup=false",
        "spring.kafka.admin.auto-create=false"})
@AutoConfigureMockMvc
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
    @Autowired
    MockMvc http;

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
    void administration_prevenue_d_un_dossier_puis_de_son_appel() throws Exception {
        var depot = "{\"aggregateId\":\"%s\",\"typeDossier\":\"APPEL_SANCTION\",\"instance\":%d}";
        var dossier = UUID.randomUUID();
        discipline.on(evenement("ReclamationDeposee", depot.formatted(dossier, 1)));
        discipline.on(evenement("ReclamationDeposee", depot.formatted(dossier, 2)));

        var envoyes = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mail, times(2)).send(envoyes.capture());
        assertThat(envoyes.getAllValues()).extracting(SimpleMailMessage::getSubject)
                .containsExactly("Nouveau dossier à traiter", "Appel à traiter");
        assertThat(envoyes.getValue().getTo()).containsExactly("administration@exemple.test");
    }

    @Test
    void sans_contact_connu_rien_n_est_envoye() throws Exception {
        discipline.on(suspension());
        verify(mail, never()).send(any(SimpleMailMessage.class));
    }

    @Test
    void seule_l_administration_lit_l_historique() throws Exception {
        discipline.on(suspension());

        http.perform(get("/notifications")).andExpect(status().isUnauthorized());
        http.perform(get("/notifications").with(jwt().authorities(new SimpleGrantedAuthority("ROLE_JOUEUR"))))
                .andExpect(status().isForbidden());
        http.perform(get("/notifications").with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMINISTRATION"))))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].sujet").value("Vous êtes suspendu(e)"));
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
