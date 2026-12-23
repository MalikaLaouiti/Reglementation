package com.reglementation.reglement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.time.LocalDate;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;

import com.reglementation.reglement.application.GererReglement;
import com.reglementation.reglement.domain.contenu.Football;

/** Real PostgreSQL and Kafka; skipped without Docker. @Testcontainers first, see the kafka-event skill. */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = "eureka.client.enabled=false")
@DirtiesContext
class ReglementIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17-alpine");

    @Container
    @ServiceConnection
    static KafkaContainer kafka = new KafkaContainer("apache/kafka:4.3.2");

    @Autowired
    GererReglement gerer;
    @Autowired
    JdbcTemplate jdbc;

    @Test
    void publier_ecrit_la_version_complete_dans_l_outbox_puis_la_publie() {
        var reglement = gerer.creer("Coupe régionale", "FOOTBALL");
        int numero = gerer.creerBrouillon(reglement.getId(), LocalDate.of(2027, 8, 1), Football.coupe());

        gerer.publier(reglement.getId(), numero);

        var cle = reglement.getId() + ":1";
        assertThat(jdbc.queryForObject(
                "select payload->'payload'->'contenu'->'departage'->>'methode' from outbox where message_key = ?",
                String.class, cle)).isEqualTo("PROLONGATION_PUIS_TIRS_AU_BUT");
        await().atMost(Duration.ofSeconds(15)).until(() -> jdbc.queryForObject(
                "select published_at is not null from outbox where message_key = ?", Boolean.class, cle));
        // The content survives the JSONB round trip intact.
        assertThat(gerer.consulter(reglement.getId()).version(1).getContenu()).isEqualTo(Football.coupe());
    }
}
