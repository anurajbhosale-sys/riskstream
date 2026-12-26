package io.riskstream.risk.it;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import io.riskstream.contracts.Outcome;
import io.riskstream.contracts.RiskDecisionMade;
import io.riskstream.contracts.Topics;
import io.riskstream.contracts.TransactionSubmitted;
import io.riskstream.risk.decision.DecisionService;
import io.riskstream.risk.support.Events;
import io.riskstream.risk.support.IntegrationTest;
import io.riskstream.risk.support.TopicProbe;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class DecisionPipelineIT extends IntegrationTest {

    @Autowired
    DecisionService decisionService;

    @Test
    void consumesTransactionAndPublishesExactlyOneDecisionWithShadowResult() throws Exception {
        try (TopicProbe decisions = new TopicProbe(Topics.DECISIONS)) {
            TransactionSubmitted e = Events.tx().account("acc-pipe-" + UUID.randomUUID()).amount(2_000).build();
            publish(e);
            await().atMost(Duration.ofSeconds(30)).until(() -> decisions.values().stream()
                    .anyMatch(v -> v.contains(e.transactionId().toString())));
            RiskDecisionMade d = decisions.values().stream().filter(v -> v.contains(e.transactionId().toString()))
                    .map(v -> json.readValue(v, RiskDecisionMade.class)).findFirst().orElseThrow();
            assertThat(d.outcome()).isEqualTo(Outcome.APPROVE);
            assertThat(d.rulesetVersion()).isEqualTo(1);
            assertThat(d.transaction()).isEqualTo(e);
            assertThat(d.degraded()).isFalse();
            assertThat(decisions.records.stream().filter(r -> r.value().contains(e.transactionId().toString())))
                    .allSatisfy(r -> assertThat(r.key()).isEqualTo(e.accountId()));

            Long shadowRows = jdbc.sql("SELECT count(*) FROM shadow_decisions WHERE transaction_id = :id")
                    .param("id", e.transactionId()).query(Long.class).single();
            assertThat(shadowRows).isEqualTo(1);
        }
    }

    @Test
    void redeliveredEventsCreateOneDecision() {
        TransactionSubmitted e = Events.tx().account("acc-redeliver-" + UUID.randomUUID()).build();
        publish(e);
        publish(e);
        await().atMost(Duration.ofSeconds(30)).until(() -> decisionCount(e.transactionId()) == 1);
        publish(e); // redelivery after the decision is committed
        // Wait for the third copy to be consumed: a later event on the same partition (same key) is decided
        // only after it, because one account's events are processed in order.
        TransactionSubmitted marker = Events.tx().account(e.accountId()).at(e.occurredAt().plusSeconds(1)).build();
        publish(marker);
        await().atMost(Duration.ofSeconds(30)).until(() -> decisionCount(marker.transactionId()) == 1);

        assertThat(decisionCount(e.transactionId())).isEqualTo(1);
        assertThat(decisionEventCount(e.transactionId())).isEqualTo(1);
    }

    @Test
    void concurrentProcessingOfTheSameEventCreatesOneDecision() throws Exception {
        TransactionSubmitted e = Events.tx().account("acc-race-" + UUID.randomUUID()).build();
        List<Callable<DecisionService.Result>> calls = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            calls.add(() -> decisionService.process(e));
        }
        try (var pool = Executors.newFixedThreadPool(8)) {
            var results = pool.invokeAll(calls).stream().map(f -> {
                try {
                    return f.get();
                } catch (Exception ex) {
                    throw new IllegalStateException(ex);
                }
            }).toList();
            assertThat(results).containsOnlyOnce(DecisionService.Result.DECIDED);
        }
        assertThat(decisionCount(e.transactionId())).isEqualTo(1);
        assertThat(decisionEventCount(e.transactionId())).isEqualTo(1);
    }

    @Test
    void preservesPerAccountOrderSoVelocityBuildsUp() {
        String account = "acc-burst-" + UUID.randomUUID();
        Instant t0 = Instant.parse("2026-02-01T10:00:00Z");
        List<TransactionSubmitted> burst = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            burst.add(Events.tx().account(account).amount(200).at(t0.plusSeconds(i * 30L)).build());
        }
        burst.forEach(this::publish);
        TransactionSubmitted last = burst.getLast();
        await().atMost(Duration.ofSeconds(30)).until(() -> decisionCount(last.transactionId()) == 1);
        Map<String, Object> row = jdbc.sql("SELECT outcome, features::text AS f, reason_codes::text AS r FROM decisions WHERE transaction_id = :id")
                .param("id", last.transactionId()).query().singleRow();
        assertThat((String) row.get("f")).contains("\"velocity1h\": 7.0");
        assertThat((String) row.get("r")).contains("VELOCITY_1H");
        assertThat(row.get("outcome")).isEqualTo("REVIEW");
    }
}
