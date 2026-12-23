package com.reglementation.arbitrage.infrastructure.messaging;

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
import com.reglementation.arbitrage.domain.commun.RegleMetierException;

@Configuration
class KafkaConfig {

    /** 3 blocking retries (keeps a match's order), then <topic>.dlq. Never retried: bad JSON, rule refusals. */
    @Bean
    DefaultErrorHandler kafkaErrorHandler(KafkaTemplate<String, String> template) {
        // Partition -1: Kafka picks it from the key, so the DLQ needs no matching partition count.
        var recoverer = new DeadLetterPublishingRecoverer(template,
                (rec, ex) -> new TopicPartition(rec.topic() + ".dlq", -1));
        var handler = new DefaultErrorHandler(recoverer, new FixedBackOff(1_000L, 3));
        handler.addNotRetryableExceptions(JsonProcessingException.class, RegleMetierException.class);
        return handler;
    }

    @Bean
    NewTopic evenements(@Value("${app.kafka.topic}") String name, @Value("${app.kafka.partitions}") int partitions) {
        return TopicBuilder.name(name).partitions(partitions).replicas(1).build();
    }

    @Bean
    NewTopic evenementsDlq(@Value("${app.kafka.topic}") String name, @Value("${app.kafka.partitions}") int partitions) {
        return TopicBuilder.name(name + ".dlq").partitions(partitions).replicas(1).build();
    }

    /** DLQs for the topics we consume; their producers own the topics themselves. */
    @Bean
    KafkaAdmin.NewTopics dlqsConsommees(@Value("${app.kafka.platform.arbitre-topic}") String arbitre,
                                        @Value("${app.kafka.platform.joueurs-topic}") String joueurs,
                                        @Value("${app.kafka.reglement-topic}") String reglement,
                                        @Value("${app.kafka.discipline-topic}") String discipline,
                                        @Value("${app.kafka.partitions}") int partitions) {
        return new KafkaAdmin.NewTopics(
                TopicBuilder.name(arbitre + ".dlq").partitions(partitions).replicas(1).build(),
                TopicBuilder.name(joueurs + ".dlq").partitions(partitions).replicas(1).build(),
                TopicBuilder.name(discipline + ".dlq").partitions(partitions).replicas(1).build(),
                TopicBuilder.name(reglement + ".dlq").partitions(partitions).replicas(1).build());
    }
}
