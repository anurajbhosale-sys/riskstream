package io.riskstream.risk.it;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import io.riskstream.contracts.TransactionSubmitted;
import io.riskstream.risk.rules.RulesetService;
import io.riskstream.risk.support.Events;
import io.riskstream.risk.support.IntegrationTest;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class RulesetAndShadowIT extends IntegrationTest {

    @Autowired
    RulesetService rulesets;

    /** The database is shared by all IT classes: put the seed state (v1 live, v2 shadow) back. */
    @AfterEach
    void restoreSeedRulesets() {
        rulesets.activate(1);
        rulesets.shadow(2);
    }

    static Map<String, Object> strictRuleset() {
        return Map.of("name", "strict-it", "reviewThreshold", 10, "declineThreshold", 90,
                "degradedReviewAmountMinor", 50_000, "notes", "everything over 5.00 goes to review",
                "rules", List.of(Map.of("code", "OVER_FIVE", "type", "HIGH_AMOUNT", "weight", 20,
                        "params", Map.of("minAmountMinor", 500))));
    }

    @Test
    void shadowRulesetIsEvaluatedButNeverChangesTheLiveDecision() {
        var admin = client("ADMIN");
        var created = admin.post().uri("/api/rulesets").body(strictRuleset()).retrieve().toEntity(Map.class);
        assertThat(created.getStatusCode().value()).isEqualTo(201);
        int version = (Integer) ((Map<?, ?>) created.getBody().get("ruleset")).get("version");
        assertThat(created.getBody().get("status")).isEqualTo("DRAFT");

        assertThat(admin.post().uri("/api/rulesets/" + version + "/shadow").retrieve().toEntity(Map.class)
                .getBody().get("status")).isEqualTo("SHADOW");

        String account = "acc-shadow-" + UUID.randomUUID();
        TransactionSubmitted e = Events.tx().account(account).amount(2_000).build();
        publish(e);
        await().atMost(Duration.ofSeconds(30)).until(() -> decisionCount(e.transactionId()) == 1);

        Map<String, Object> live = jdbc.sql("SELECT outcome, ruleset_version FROM decisions WHERE transaction_id = :id")
                .param("id", e.transactionId()).query().singleRow();
        Map<String, Object> shadow = jdbc.sql("SELECT outcome, live_outcome FROM shadow_decisions WHERE transaction_id = :id AND ruleset_version = :v")
                .param("id", e.transactionId()).param("v", version).query().singleRow();
        assertThat(live.get("outcome")).isEqualTo("APPROVE");
        assertThat(live.get("ruleset_version")).isEqualTo(1);
        assertThat(shadow.get("outcome")).isEqualTo("REVIEW");
        assertThat(shadow.get("live_outcome")).isEqualTo("APPROVE");
        String event = jdbc.sql("SELECT payload FROM outbox WHERE aggregate_id = :id").param("id", e.transactionId())
                .query(String.class).single();
        assertThat(event).contains("\"outcome\":\"APPROVE\"").contains("\"rulesetVersion\":1");

        var report = client("ANALYST").get().uri("/api/shadow/report?version=" + version).retrieve()
                .toEntity(Map.class).getBody();
        assertThat(((Number) report.get("compared")).longValue()).isGreaterThanOrEqualTo(1);
        assertThat(((Number) report.get("escalated")).longValue()).isGreaterThanOrEqualTo(1);
        Map<?, ?> matrix = (Map<?, ?>) report.get("matrix");
        assertThat(((Number) ((Map<?, ?>) matrix.get("APPROVE")).get("REVIEW")).longValue()).isGreaterThanOrEqualTo(1);
        assertThat((List<?>) report.get("recentDifferences")).isNotEmpty();

        // Promote it: now it drives live decisions, the old live version retires.
        admin.post().uri("/api/rulesets/" + version + "/activate").retrieve().toBodilessEntity();
        assertThat(rulesets.current().live().version()).isEqualTo(version);
        assertThat(rulesets.get(1).orElseThrow().status().name()).isEqualTo("RETIRED");
        TransactionSubmitted next = Events.tx().account(account).amount(2_000).at(e.occurredAt().plusSeconds(60)).build();
        publish(next);
        await().atMost(Duration.ofSeconds(30)).until(() -> decisionCount(next.transactionId()) == 1);
        assertThat(jdbc.sql("SELECT outcome FROM decisions WHERE transaction_id = :id").param("id", next.transactionId())
                .query(String.class).single()).isEqualTo("REVIEW");
    }

    @Test
    void onlyAdminsManageRulesetsAndInvalidRulesetsAreRejected() {
        assertThat(client("ANALYST").post().uri("/api/rulesets").body(strictRuleset()).retrieve().toBodilessEntity()
                .getStatusCode().value()).isEqualTo(403);
        assertThat(client("ANALYST").get().uri("/api/rulesets").retrieve().toBodilessEntity().getStatusCode().value())
                .isEqualTo(200);
        Map<String, Object> bad = new java.util.HashMap<>(strictRuleset());
        bad.put("rules", List.of(Map.of("code", "BAD", "type", "VELOCITY", "weight", 10,
                "params", Map.of("window", "1h", "max", "many"))));
        assertThat(client("ADMIN").post().uri("/api/rulesets").body(bad).retrieve().toBodilessEntity()
                .getStatusCode().value()).isEqualTo(400);
    }

    @Test
    void decisionsApiRequiresAuthentication() {
        var anonymous = org.springframework.web.client.RestClient.builder().baseUrl("http://localhost:" + port)
                .defaultStatusHandler(s -> true, (req, res) -> { }).build();
        assertThat(anonymous.get().uri("/api/decisions").retrieve().toBodilessEntity().getStatusCode().value())
                .isEqualTo(401);
        assertThat(client("ANALYST").get().uri("/api/decisions?limit=5").retrieve().toBodilessEntity()
                .getStatusCode().value()).isEqualTo(200);
    }
}
