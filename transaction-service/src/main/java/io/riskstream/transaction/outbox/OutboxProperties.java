package io.riskstream.transaction.outbox;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("riskstream.outbox")
/**
 * @param linger after a wakeup, how long to wait (since the previous drain started) so commits that arrive close
 *               together are published as one batch; bounds the relay to about 1/linger drains per second
 * @param wakeupOnCommit publish right after each commit; false restores pure polling (kept for A/B measurement)
 */
public record OutboxProperties(Duration pollInterval, int batchSize, Duration sendTimeout, Duration retention,
                               Duration linger, Boolean wakeupOnCommit) {
    public OutboxProperties {
        if (pollInterval == null) pollInterval = Duration.ofMillis(100);
        if (batchSize <= 0) batchSize = 200;
        if (sendTimeout == null) sendTimeout = Duration.ofSeconds(10);
        if (retention == null) retention = Duration.ofHours(1);
        if (linger == null) linger = Duration.ofMillis(10);
        if (wakeupOnCommit == null) wakeupOnCommit = true;
    }
}
