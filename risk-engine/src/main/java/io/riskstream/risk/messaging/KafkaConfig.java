package io.riskstream.risk.messaging;

import io.micrometer.core.instrument.MeterRegistry;
import io.riskstream.contracts.Topics;
import java.time.Duration;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.TopicPartition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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

    private static final Logger log = LoggerFactory.getLogger(KafkaConfig.class);

    @Bean
    NewTopic transactionsTopic(@Value("${riskstream.kafka.partitions:6}") int partitions) {
        return TopicBuilder.name(Topics.TRANSACTIONS).partitions(partitions).replicas(1).build();
    }

    /** Same partition count as the source so a dead letter keeps its original partition number. */
    @Bean
    NewTopic deadLetterTopic(@Value("${riskstream.kafka.partitions:6}") int partitions) {
        return TopicBuilder.name(Topics.TRANSACTIONS_DLT).partitions(partitions).replicas(1).build();
    }

    @Bean
    NewTopic decisionsTopic(@Value("${riskstream.kafka.partitions:6}") int partitions) {
        return TopicBuilder.name(Topics.DECISIONS).partitions(partitions).replicas(1).build();
    }

    /**
     * Retries transient failures with exponential backoff (200 ms, 400 ms, 800 ms, 1.6 s by default), then
     * publishes the record to {@code transactions.v1.dlt} with exception headers and commits past it, so one bad
     * record cannot block its partition. Poison messages skip the retries.
     */
    @Bean
    DefaultErrorHandler kafkaErrorHandler(KafkaTemplate<String, String> template, MeterRegistry meters,
                                          @Value("${riskstream.kafka.retry.initial-interval:200ms}") Duration initial,
                                          @Value("${riskstream.kafka.retry.multiplier:2.0}") double multiplier,
                                          @Value("${riskstream.kafka.retry.max-interval:5s}") Duration max,
                                          @Value("${riskstream.kafka.retry.max-retries:4}") int maxRetries) {
        DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(template,
                (record, ex) -> {
                    log.warn("sending {}-{}@{} to DLT: {}", record.topic(), record.partition(), record.offset(),
                            ex.getMessage());
                    meters.counter("riskstream.consumer.dead_lettered",
                            "exception", rootCause(ex).getClass().getSimpleName()).increment();
                    return new TopicPartition(Topics.TRANSACTIONS_DLT, record.partition());
                });
        ExponentialBackOffWithMaxRetries backOff = new ExponentialBackOffWithMaxRetries(maxRetries);
        backOff.setInitialInterval(initial.toMillis());
        backOff.setMultiplier(multiplier);
        backOff.setMaxInterval(max.toMillis());
        DefaultErrorHandler handler = new DefaultErrorHandler(recoverer, backOff);
        handler.addNotRetryableExceptions(PoisonMessageException.class);
        handler.setRetryListeners((record, ex, attempt) -> meters.counter("riskstream.consumer.retries").increment());
        return handler;
    }

    static Throwable rootCause(Throwable t) {
        Throwable c = t;
        while (c.getCause() != null && c.getCause() != c) {
            c = c.getCause();
        }
        return c;
    }
}
