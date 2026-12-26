package io.riskstream.transaction.config;

import io.riskstream.contracts.Topics;
import java.time.Clock;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableScheduling
@ConfigurationPropertiesScan("io.riskstream.transaction")
public class PlatformConfig {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    /** Partition count bounds risk-engine consumer parallelism; ordering is per account key. */
    @Bean
    NewTopic transactionsTopic(@Value("${riskstream.kafka.partitions:6}") int partitions) {
        return TopicBuilder.name(Topics.TRANSACTIONS).partitions(partitions).replicas(1).build();
    }
}
