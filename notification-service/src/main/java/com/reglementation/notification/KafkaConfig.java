package com.reglementation.notification;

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

    /** A mail server that is down gets a few retries, then the event goes to <topic>.dlq. */
    @Bean
    DefaultErrorHandler kafkaErrorHandler(KafkaTemplate<String, String> template) {
        // Partition -1: Kafka picks it from the key, so the DLQ needs no matching partition count.
        var recoverer = new DeadLetterPublishingRecoverer(template,
                (rec, ex) -> new TopicPartition(rec.topic() + ".dlq", -1));
        var handler = new DefaultErrorHandler(recoverer, new FixedBackOff(2_000L, 5));
        handler.addNotRetryableExceptions(JsonProcessingException.class);
        return handler;
    }

    /** Only the DLQs we write to; producers own the topics we consume. */
    @Bean
    KafkaAdmin.NewTopics topics(@Value("${app.kafka.discipline-topic}") String discipline,
                                @Value("${app.kafka.joueurs-topic}") String joueurs,
                                @Value("${app.kafka.partitions}") int partitions) {
        return new KafkaAdmin.NewTopics(dlq(discipline, partitions), dlq(joueurs, partitions));
    }

    private static NewTopic dlq(String topic, int partitions) {
        return TopicBuilder.name(topic + ".dlq").partitions(partitions).replicas(1).build();
    }
}
