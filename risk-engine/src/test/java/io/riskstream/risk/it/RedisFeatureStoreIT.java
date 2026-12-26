package io.riskstream.risk.it;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import io.riskstream.contracts.TransactionSubmitted;
import io.riskstream.risk.features.FeatureStore;
import io.riskstream.risk.features.FeatureVector;
import io.riskstream.risk.features.InMemoryFeatureStore;
import io.riskstream.risk.features.RedisFeatureStore;
import io.riskstream.risk.rules.RuleEngine;
import io.riskstream.risk.support.Containers;
import io.riskstream.risk.support.Events;
import io.riskstream.risk.support.IntegrationTest;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;

class RedisFeatureStoreIT extends IntegrationTest {

    @Autowired
    RedisFeatureStore store;

    @Autowired
    StringRedisTemplate redis;

    final Instant t0 = Instant.parse("2026-02-01T10:00:00Z");

    @Test
    void matchesInMemoryReferenceImplementation() {
        String account = "acc-ref-" + UUID.randomUUID();
        FeatureStore reference = new InMemoryFeatureStore();
        String[] devices = {"d1", "d1", "d2", "d1", "d3", "d3"};
        for (int i = 0; i < devices.length; i++) {
            TransactionSubmitted e = Events.tx().account(account).device(devices[i]).amount(1000 + i * 700L)
                    .at(t0.plus(Duration.ofMinutes(i * 17L))).location(40 + i, -74 + i * 3).build();
            assertThat(store.computeAndRecord(e)).isEqualTo(reference.computeAndRecord(e));
        }
    }

    @Test
    void recordingTheSameEventTwiceIsIdempotent() {
        String account = "acc-idem-" + UUID.randomUUID();
        store.computeAndRecord(Events.tx().account(account).device("old").at(t0).build());
        TransactionSubmitted e = Events.tx().account(account).device("new").at(t0.plusSeconds(60)).build();
        FeatureVector first = store.computeAndRecord(e);
        FeatureVector second = store.computeAndRecord(e);
        assertThat(second).isEqualTo(first);
        assertThat(first.newDevice()).isTrue();
        assertThat(redis.opsForZSet().zCard("rs:acct:{" + account + "}:events")).isEqualTo(2);
        assertThat(redis.getExpire("rs:acct:{" + account + "}:events")).isPositive();
    }

    @Test
    void outOfOrderEventsDoNotCountTowardsEarlierTransactions() {
        String account = "acc-ooo-" + UUID.randomUUID();
        store.computeAndRecord(Events.tx().account(account).at(t0.plusSeconds(600)).build());
        FeatureVector f = store.computeAndRecord(Events.tx().account(account).at(t0).build());
        assertThat(f.priorCount()).isZero();
    }

    @Test
    void redisOutageProducesDegradedDecisionsAndRecovers() {
        String account = "acc-redis-down-" + UUID.randomUUID();
        TransactionSubmitted small = Events.tx().account(account).amount(1_000).at(t0).build();
        TransactionSubmitted large = Events.tx().account(account).amount(75_000).at(t0.plusSeconds(60)).build();
        Containers.pauseRedis();
        try {
            assertThat(store.computeAndRecord(Events.tx().account(account).build()).available()).isFalse();
            publish(small);
            publish(large);
            await().atMost(Duration.ofSeconds(30)).until(() -> decisionCount(large.transactionId()) == 1);
        } finally {
            Containers.unpauseRedis();
        }
        Map<String, Object> s = row(small.transactionId());
        Map<String, Object> l = row(large.transactionId());
        assertThat(s.get("degraded")).isEqualTo(true);
        assertThat(s.get("outcome")).isEqualTo("APPROVE");
        assertThat((String) s.get("reasons")).contains(RuleEngine.FEATURES_UNAVAILABLE);
        assertThat(l.get("degraded")).isEqualTo(true);
        assertThat(l.get("outcome")).isEqualTo("REVIEW");
        assertThat((String) l.get("reasons")).contains(RuleEngine.DEGRADED_AMOUNT_REVIEW);

        // Once Redis is back and the breaker half-opens, scoring uses features again.
        await().atMost(Duration.ofSeconds(30)).pollInterval(Duration.ofMillis(500)).until(() ->
                store.computeAndRecord(Events.tx().account(account).at(t0.plusSeconds(120)).build()).available());
        TransactionSubmitted after = Events.tx().account(account).amount(1_000).at(t0.plusSeconds(180)).build();
        publish(after);
        await().atMost(Duration.ofSeconds(30)).until(() -> decisionCount(after.transactionId()) == 1);
        assertThat(row(after.transactionId()).get("degraded")).isEqualTo(false);
    }

    private Map<String, Object> row(UUID id) {
        return jdbc.sql("SELECT outcome, degraded, reason_codes::text AS reasons FROM decisions WHERE transaction_id = :id")
                .param("id", id).query().singleRow();
    }
}
