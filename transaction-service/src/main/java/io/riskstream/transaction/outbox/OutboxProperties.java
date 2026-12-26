package io.riskstream.transaction.outbox;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("riskstream.outbox")
public record OutboxProperties(Duration pollInterval, int batchSize, Duration sendTimeout, Duration retention) {
    public OutboxProperties {
        if (pollInterval == null) pollInterval = Duration.ofMillis(100);
        if (batchSize <= 0) batchSize = 200;
        if (sendTimeout == null) sendTimeout = Duration.ofSeconds(10);
        if (retention == null) retention = Duration.ofHours(1);
    }
}
