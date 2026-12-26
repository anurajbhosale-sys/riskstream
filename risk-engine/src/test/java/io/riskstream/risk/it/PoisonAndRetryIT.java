package io.riskstream.risk.it;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import io.riskstream.contracts.Topics;
import io.riskstream.contracts.TransactionSubmitted;
import io.riskstream.risk.features.FeatureStore;
import io.riskstream.risk.features.FeatureVector;
import io.riskstream.risk.features.RedisFeatureStore;
import io.riskstream.risk.support.Events;
import io.riskstream.risk.support.IntegrationTest;
import io.riskstream.risk.support.TopicProbe;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;

@Import(PoisonAndRetryIT.FlakyStoreConfig.class)
class PoisonAndRetryIT extends IntegrationTest {

    /** Fails every call for accounts starting with "acc-flaky" while {@code failing} is set. */
    static class FlakyFeatureStore implements FeatureStore {
        static volatile boolean failing = true;
        static final AtomicInteger attempts = new AtomicInteger();
        private final RedisFeatureStore delegate;

        FlakyFeatureStore(RedisFeatureStore delegate) {
            this.delegate = delegate;
        }

        @Override
        public FeatureVector computeAndRecord(TransactionSubmitted tx) {
            if (tx.accountId().startsWith("acc-flaky")) {
                attempts.incrementAndGet();
                if (failing) {
                    throw new IllegalStateException("simulated transient failure");
                }
            }
            return delegate.computeAndRecord(tx);
        }
    }

    @TestConfiguration
    static class FlakyStoreConfig {
        @Bean
        @Primary
        FeatureStore flakyFeatureStore(RedisFeatureStore real) {
            return new FlakyFeatureStore(real);
        }
    }

    @Autowired
    FeatureStore featureStore;

    long deadLetters(String fragment) {
        return jdbc.sql("SELECT count(*) FROM dead_letters WHERE payload LIKE :p").param("p", "%" + fragment + "%")
                .query(Long.class).single();
    }

    @Test
    void poisonMessagesGoStraightToDeadLetterTopicWithoutBlockingThePartition() throws Exception {
        String account = "acc-poison-" + UUID.randomUUID();
        TransactionSubmitted valid = Events.tx().account(account).build();
        String negativeAmount = json.writeValueAsString(Events.tx().account(account).build())
                .replaceFirst("\"amountMinor\":\\d+", "\"amountMinor\":-1");
        String futureSchema = json.writeValueAsString(Events.tx().account(account).build())
                .replaceFirst("\"schemaVersion\":1", "\"schemaVersion\":99");

        try (TopicProbe dlt = new TopicProbe(Topics.TRANSACTIONS_DLT)) {
            TopicProbe.send(Topics.TRANSACTIONS, account, "{not json " + account);
            TopicProbe.send(Topics.TRANSACTIONS, account, negativeAmount);
            TopicProbe.send(Topics.TRANSACTIONS, account, futureSchema);
            publish(valid); // same key, same partition, behind the poison records

            await().atMost(Duration.ofSeconds(30)).until(() -> decisionCount(valid.transactionId()) == 1);
            await().atMost(Duration.ofSeconds(30)).until(() -> dlt.values().stream()
                    .filter(v -> v.contains(account)).count() == 3);
            var headers = dlt.records.stream().filter(r -> r.value().contains(account)).findFirst().orElseThrow()
                    .headers();
            assertThat(headers.lastHeader("kafka_dlt-exception-message")).isNotNull();
            assertThat(headers.lastHeader("kafka_dlt-original-topic")).isNotNull();
        }
        await().atMost(Duration.ofSeconds(30)).until(() -> deadLetters(account) == 3);
        Map<String, Object> row = jdbc.sql("SELECT exception_class, exception_message FROM dead_letters WHERE payload LIKE :p LIMIT 1")
                .param("p", "{not json " + account + "%").query().singleRow();
        assertThat((String) row.get("exception_class")).endsWith("PoisonMessageException");
    }

    @Test
    void transientFailuresRetryWithBackoffThenDeadLetterAndCanBeReplayed() {
        FlakyFeatureStore.failing = true;
        FlakyFeatureStore.attempts.set(0);
        TransactionSubmitted e = Events.tx().account("acc-flaky-" + UUID.randomUUID()).build();
        publish(e);

        await().atMost(Duration.ofSeconds(30)).until(() -> deadLetters(e.transactionId().toString()) == 1);
        // 1 delivery + 4 retries (riskstream.kafka.retry.max-retries)
        assertThat(FlakyFeatureStore.attempts.get()).isEqualTo(5);
        assertThat(decisionCount(e.transactionId())).isZero();

        // The dependency recovers; an admin replays the dead letter.
        FlakyFeatureStore.failing = false;
        Long id = jdbc.sql("SELECT id FROM dead_letters WHERE payload LIKE :p")
                .param("p", "%" + e.transactionId() + "%").query(Long.class).single();
        var analystAttempt = client("ANALYST").post().uri("/api/admin/dead-letters/replay")
                .body(Map.of("ids", List.of(id))).retrieve().toBodilessEntity();
        assertThat(analystAttempt.getStatusCode().value()).isEqualTo(403);

        var res = client("ADMIN").post().uri("/api/admin/dead-letters/replay").body(Map.of("ids", List.of(id)))
                .retrieve().toEntity(Map.class);
        assertThat(res.getStatusCode().value()).isEqualTo(200);
        assertThat((List<?>) res.getBody().get("replayed")).hasSize(1);

        await().atMost(Duration.ofSeconds(30)).until(() -> decisionCount(e.transactionId()) == 1);
        Integer replays = jdbc.sql("SELECT replay_count FROM dead_letters WHERE id = :id").param("id", id)
                .query(Integer.class).single();
        assertThat(replays).isEqualTo(1);

        // Replaying again is harmless: the consumer is idempotent.
        client("ADMIN").post().uri("/api/admin/dead-letters/replay").body(Map.of("ids", List.of(id)))
                .retrieve().toBodilessEntity();
        TransactionSubmitted marker = Events.tx().account(e.accountId()).at(e.occurredAt().plusSeconds(5)).build();
        publish(marker);
        await().atMost(Duration.ofSeconds(30)).until(() -> decisionCount(marker.transactionId()) == 1);
        assertThat(decisionCount(e.transactionId())).isEqualTo(1);
        assertThat(decisionEventCount(e.transactionId())).isEqualTo(1);
    }
}
