package io.riskstream.risk.config;

import io.lettuce.core.ClientOptions;
import io.lettuce.core.TimeoutOptions;
import java.time.Clock;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.boot.data.redis.autoconfigure.LettuceClientConfigurationBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableScheduling
@ConfigurationPropertiesScan("io.riskstream.risk")
public class PlatformConfig {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    /**
     * Fail fast while Redis is disconnected instead of queueing commands until they time out, so the circuit
     * breaker sees failures quickly and degraded scoring kicks in. See ADR 0004.
     */
    @Bean
    LettuceClientConfigurationBuilderCustomizer lettuceFailFast() {
        return b -> b.clientOptions(ClientOptions.builder()
                .disconnectedBehavior(ClientOptions.DisconnectedBehavior.REJECT_COMMANDS)
                .timeoutOptions(TimeoutOptions.enabled(Duration.ofMillis(250)))
                .autoReconnect(true)
                .build());
    }
}
