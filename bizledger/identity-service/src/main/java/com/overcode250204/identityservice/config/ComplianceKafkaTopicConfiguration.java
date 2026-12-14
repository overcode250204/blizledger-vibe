package com.overcode250204.identityservice.config;

import org.apache.kafka.common.config.TopicConfig;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

@Configuration
public class ComplianceKafkaTopicConfiguration {
    @Bean
    NewTopic complianceEventsTopic(
            @Value("${bizledger.messaging.compliance.partitions:3}") int partitions,
            @Value("${bizledger.messaging.compliance.replication-factor:1}") int replicationFactor,
            @Value("${bizledger.messaging.compliance.retention-ms:604800000}") long retentionMs) {
        return TopicBuilder.name("compliance.events")
                .partitions(Math.max(1, partitions))
                .replicas((short) Math.max(1, Math.min(Short.MAX_VALUE, replicationFactor)))
                .config(TopicConfig.RETENTION_MS_CONFIG, Long.toString(Math.max(1, retentionMs)))
                .build();
    }
}
