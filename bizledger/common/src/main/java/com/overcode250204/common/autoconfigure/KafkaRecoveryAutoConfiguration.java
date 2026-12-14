package com.overcode250204.common.autoconfigure;

import com.overcode250204.common.messaging.KafkaDeadLetterReplayController;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.support.ExponentialBackOffWithMaxRetries;
import org.springframework.util.backoff.BackOff;

import java.time.Duration;
import java.util.List;

@AutoConfiguration(afterName = "org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration")
@ConditionalOnClass({KafkaTemplate.class, DefaultErrorHandler.class})
@ConditionalOnProperty(prefix = "bizledger.messaging.recovery", name = "enabled", havingValue = "true")
@Import(KafkaDeadLetterReplayController.class)
public class KafkaRecoveryAutoConfiguration {
    @Bean
    DefaultErrorHandler kafkaDeadLetterErrorHandler(
            KafkaTemplate<Object, Object> kafkaTemplate,
            @Value("${bizledger.messaging.recovery.dead-letter-topic-prefix}") String deadLetterTopicPrefix,
            @Value("${bizledger.messaging.recovery.max-retries:4}") int maxRetries,
            @Value("${bizledger.messaging.recovery.initial-backoff-ms:1000}") long initialBackoffMs,
            @Value("${bizledger.messaging.recovery.max-backoff-ms:30000}") long maxBackoffMs,
            @Value("${bizledger.messaging.recovery.backoff-multiplier:2.0}") double multiplier) {
        DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(
                kafkaTemplate,
                (record, exception) -> new org.apache.kafka.common.TopicPartition(
                        deadLetterTopicPrefix + record.topic(), -1));
        recoverer.setFailIfSendResultIsError(true);
        recoverer.setWaitForSendResultTimeout(Duration.ofSeconds(10));
        recoverer.setVerifyPartition(false);

        ExponentialBackOffWithMaxRetries backOff = new ExponentialBackOffWithMaxRetries(maxRetries);
        backOff.setInitialInterval(initialBackoffMs);
        backOff.setMultiplier(multiplier);
        backOff.setMaxInterval(maxBackoffMs);
        return new DefaultErrorHandler(recoverer, (BackOff) backOff);
    }

    @Bean
    KafkaAdmin.NewTopics deadLetterTopics(
            @Value("${bizledger.messaging.recovery.source-topics}") List<String> sourceTopics,
            @Value("${bizledger.messaging.recovery.dead-letter-topic-prefix}") String deadLetterTopicPrefix,
            @Value("${bizledger.messaging.recovery.partitions:3}") int partitions,
            @Value("${bizledger.messaging.recovery.replication-factor:1}") int replicationFactor,
            @Value("${bizledger.messaging.recovery.retention-ms:2592000000}") long retentionMs) {
        NewTopic[] topics = sourceTopics.stream()
                .map(topic -> TopicBuilder.name(deadLetterTopicPrefix + topic)
                        .partitions(partitions)
                        .replicas(replicationFactor)
                        .config("retention.ms", Long.toString(retentionMs))
                        .build())
                .toArray(NewTopic[]::new);
        return new KafkaAdmin.NewTopics(topics);
    }
}
