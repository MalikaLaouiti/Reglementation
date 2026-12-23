package com.reglementation.reglement.infrastructure.messaging;

import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.config.TopicConfig;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

/** reglement-service only produces. Its topic is compacted: one record per regulation version, kept forever. */
@Configuration
class KafkaConfig {

    @Bean
    NewTopic evenements(@Value("${app.kafka.topic}") String name, @Value("${app.kafka.partitions}") int partitions) {
        return TopicBuilder.name(name).partitions(partitions).replicas(1)
                .config(TopicConfig.CLEANUP_POLICY_CONFIG, TopicConfig.CLEANUP_POLICY_COMPACT)
                .build();
    }
}
