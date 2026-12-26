package io.riskstream.risk.features;

import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import io.riskstream.contracts.TransactionSubmitted;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ZSetOperations.TypedTuple;
import org.springframework.stereotype.Component;

/**
 * Sliding-window features in Redis.
 *
 * <ul>
 *   <li>{@code rs:acct:{id}:events}: sorted set, score = occurredAt millis, member = encoded {@link HistoryEvent}.
 *       Re-adding the same member is a no-op, which makes redelivery idempotent.</li>
 *   <li>{@code rs:acct:{id}:devices}: hash deviceId to "firstTxId|firstSeenMillis" (HSETNX, so the first
 *       writer wins and a redelivery of that first transaction still sees the device as new).</li>
 * </ul>
 *
 * Failure behaviour: every call goes through the {@code redis} circuit breaker with a short command timeout.
 * On any Redis error, or while the breaker is open, the transaction is scored with
 * {@link FeatureVector#unavailable()} and the rule engine applies its degraded policy. That transaction is
 * not added to the history.
 */
@Component
public class RedisFeatureStore implements FeatureStore {

    private static final Logger log = LoggerFactory.getLogger(RedisFeatureStore.class);
    static final int MAX_EVENTS_PER_ACCOUNT = 500;
    static final Duration EVENTS_TTL = FeatureCalculator.WINDOW.plusDays(2);
    static final Duration DEVICES_TTL = Duration.ofDays(180);

    private final StringRedisTemplate redis;
    private final CircuitBreaker breaker;
    private final Counter unavailable;
    private final Timer latency;

    public RedisFeatureStore(StringRedisTemplate redis, CircuitBreakerRegistry breakers, MeterRegistry meters) {
        this.redis = redis;
        this.breaker = breakers.circuitBreaker("redis");
        this.unavailable = Counter.builder("riskstream.features.unavailable")
                .description("Transactions scored without Redis features").register(meters);
        this.latency = Timer.builder("riskstream.features.latency").publishPercentileHistogram().register(meters);
    }

    @Override
    public FeatureVector computeAndRecord(TransactionSubmitted tx) {
        try {
            return breaker.executeSupplier(() -> latency.record(() -> doCompute(tx)));
        } catch (CallNotPermittedException e) {
            unavailable.increment();
            return FeatureVector.unavailable();
        } catch (DataAccessException | IllegalStateException e) {
            unavailable.increment();
            log.warn("Redis unavailable, scoring {} in degraded mode: {}", tx.transactionId(), e.toString());
            return FeatureVector.unavailable();
        }
    }

    private FeatureVector doCompute(TransactionSubmitted tx) {
        String eventsKey = "rs:acct:{" + tx.accountId() + "}:events";
        String devicesKey = "rs:acct:{" + tx.accountId() + "}:devices";
        long t = tx.occurredAt().toEpochMilli();

        Set<TypedTuple<String>> raw = redis.opsForZSet()
                .rangeByScoreWithScores(eventsKey, t - FeatureCalculator.WINDOW.toMillis(), t);
        List<HistoryEvent> history = new ArrayList<>(raw == null ? 0 : raw.size());
        if (raw != null) {
            for (TypedTuple<String> tuple : raw) {
                history.add(HistoryEvent.decode(tuple.getValue(), tuple.getScore()));
            }
        }
        Object device = redis.opsForHash().get(devicesKey, tx.deviceId());
        Long firstSeen = null;
        if (device != null) {
            String[] parts = device.toString().split("\\|");
            if (!parts[0].equals(tx.transactionId().toString())) {
                firstSeen = Long.parseLong(parts[1]);
            }
        }

        FeatureVector features = FeatureCalculator.compute(tx, history, firstSeen);

        HistoryEvent self = HistoryEvent.of(tx);
        redis.executePipelined((org.springframework.data.redis.core.RedisCallback<Object>) conn -> {
            byte[] ek = eventsKey.getBytes();
            byte[] dk = devicesKey.getBytes();
            conn.zSetCommands().zAdd(ek, t, self.encode().getBytes());
            conn.zSetCommands().zRemRangeByScore(ek, Double.NEGATIVE_INFINITY,
                    t - FeatureCalculator.WINDOW.toMillis() - Duration.ofDays(1).toMillis());
            conn.zSetCommands().zRemRange(ek, 0, -(MAX_EVENTS_PER_ACCOUNT + 1));
            conn.keyCommands().expire(ek, EVENTS_TTL.toSeconds());
            conn.hashCommands().hSetNX(dk, tx.deviceId().getBytes(), (tx.transactionId() + "|" + t).getBytes());
            conn.keyCommands().expire(dk, DEVICES_TTL.toSeconds());
            return null;
        });
        return features;
    }
}
