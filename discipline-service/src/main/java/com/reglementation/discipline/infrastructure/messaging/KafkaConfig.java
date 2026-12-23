package com.reglementation.discipline.infrastructure.messaging;

import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.TopicPartition;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

import com.fasterxml.jackson.core.JsonProcessingException;

@Configuration
class KafkaConfig {

    /** Blocking retries keep a match's order and leave time for a missing rule version to arrive; then <topic>.dlq. */
    @Bean
    DefaultErrorHandler kafkaErrorHandler(KafkaTemplate<String, String> template) {
        // Partition -1: Kafka picks it from the key, so the DLQ needs no matching partition count.
        var recoverer = new DeadLetterPublishingRecoverer(template,
                (rec, ex) -> new TopicPartition(rec.topic() + ".dlq", -1));
        var handler = new DefaultErrorHandler(recoverer, new FixedBackOff(2_000L, 5));
        handler.addNotRetryableExceptions(JsonProcessingException.class);
        return handler;
    }

    @Bean
    KafkaAdmin.NewTopics topics(@Value("${app.kafka.topic}") String discipline,
                                @Value("${app.kafka.reglement-topic}") String reglement,
                                @Value("${app.kafka.arbitrage-topic}") String arbitrage,
                                @Value("${app.kafka.platform.joueurs-topic}") String joueurs,
                                @Value("${app.kafka.partitions}") int partitions) {
        // Our topic, and the DLQs we write to; producers own the topics we consume.
        return new KafkaAdmin.NewTopics(topic(discipline, partitions), topic(reglement + ".dlq", partitions),
                topic(arbitrage + ".dlq", partitions), topic(joueurs + ".dlq", partitions));
    }

    private static NewTopic topic(String nom, int partitions) {
        return TopicBuilder.name(nom).partitions(partitions).replicas(1).build();
    }
}
