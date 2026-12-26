package io.riskstream.cases.messaging;

import io.riskstream.contracts.Topics;
import java.time.Duration;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.TopicPartition;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.support.ExponentialBackOffWithMaxRetries;

@Configuration
public class KafkaConfig {

    public static final String DECISIONS_DLT = Topics.DECISIONS + ".case-service.dlt";

    /** Declared here too (idempotent) so case-service can start before risk-engine has created it. */
    @Bean
    NewTopic decisionsTopic(@Value("${riskstream.kafka.partitions:6}") int partitions) {
        return TopicBuilder.name(Topics.DECISIONS).partitions(partitions).replicas(1).build();
    }

    @Bean
    NewTopic decisionsDeadLetterTopic(@Value("${riskstream.kafka.partitions:6}") int partitions) {
        return TopicBuilder.name(DECISIONS_DLT).partitions(partitions).replicas(1).build();
    }

    @Bean
    DefaultErrorHandler kafkaErrorHandler(KafkaTemplate<String, String> template) {
        var recoverer = new DeadLetterPublishingRecoverer(template,
                (record, ex) -> new TopicPartition(DECISIONS_DLT, record.partition()));
        var backOff = new ExponentialBackOffWithMaxRetries(4);
        backOff.setInitialInterval(Duration.ofMillis(200).toMillis());
        backOff.setMultiplier(2.0);
        backOff.setMaxInterval(Duration.ofSeconds(5).toMillis());
        var handler = new DefaultErrorHandler(recoverer, backOff);
        handler.addNotRetryableExceptions(tools.jackson.core.JacksonException.class, IllegalArgumentException.class);
        return handler;
    }
}
