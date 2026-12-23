package com.reglementation.discipline.infrastructure.messaging;

import java.util.UUID;
import java.util.concurrent.TimeUnit;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Sends outbox rows to Kafka in order. At-least-once: consumers deduplicate on eventId. */
@Component
class OutboxRelay {

    private static final long RELAY_LOCK = 4_200_004L; // one active relay per service database

    private final JdbcTemplate jdbc;
    private final KafkaTemplate<String, String> kafka;

    OutboxRelay(JdbcTemplate jdbc, KafkaTemplate<String, String> kafka) {
        this.jdbc = jdbc;
        this.kafka = kafka;
    }

    record Row(UUID id, String topic, String key, String payload) {
    }

    @Scheduled(fixedDelayString = "${app.outbox.poll-ms:200}")
    @Transactional
    public void relay() throws Exception {
        // Two relays could send one match's events out of order: only the lock holder relays.
        Boolean leader = jdbc.queryForObject("select pg_try_advisory_xact_lock(?)", Boolean.class, RELAY_LOCK);
        if (!Boolean.TRUE.equals(leader)) return;
        var rows = jdbc.query("""
                select id, topic, message_key, payload::text from outbox
                where published_at is null order by seq limit 100""",
                (rs, i) -> new Row(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4)));
        for (var r : rows) {
            kafka.send(r.topic(), r.key(), r.payload()).get(5, TimeUnit.SECONDS); // wait for the broker ack
            jdbc.update("update outbox set published_at = now() where id = ?", r.id());
        }
        // A failure rolls back the marks: those rows are sent again, and consumers deduplicate.
    }

    @Scheduled(cron = "0 0 3 * * *")
    @Transactional
    public void purge() {
        jdbc.update("delete from outbox where published_at < now() - interval '7 days'");
    }
}
