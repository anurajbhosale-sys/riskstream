package io.riskstream.risk.decision;

import io.riskstream.contracts.Outcome;
import io.riskstream.contracts.RiskDecisionMade;
import io.riskstream.contracts.TriggeredRule;
import io.riskstream.risk.rules.Evaluation;
import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@Repository
public class DecisionRepository {

    private final JdbcClient jdbc;
    private final JsonMapper json;

    public DecisionRepository(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    public boolean exists(UUID transactionId) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM decisions WHERE transaction_id = :id)")
                .param("id", transactionId).query(Boolean.class).single();
    }

    /** @return true if inserted; false if this transaction already has a decision (redelivery). */
    public boolean insertIfAbsent(RiskDecisionMade d) {
        var tx = d.transaction();
        return jdbc.sql("""
                INSERT INTO decisions (transaction_id, event_id, account_id, outcome, score, reason_codes,
                  triggered_rules, ruleset_version, features, degraded, amount_minor, currency, merchant_name,
                  merchant_category, country, occurred_at, received_at, decided_at)
                VALUES (:txId, :eventId, :account, :outcome, :score, string_to_array(:reasons, ','),
                  CAST(:rules AS jsonb), :version, CAST(:features AS jsonb), :degraded, :amount, :currency,
                  :merchant, :mcc, :country, :occurredAt, :receivedAt, :decidedAt)
                ON CONFLICT (transaction_id) DO NOTHING
                """)
                .param("txId", d.transactionId()).param("eventId", d.eventId()).param("account", d.accountId())
                .param("outcome", d.outcome().name()).param("score", d.score())
                .param("reasons", String.join(",", d.reasonCodes()))
                .param("rules", json.writeValueAsString(d.triggeredRules()))
                .param("version", d.rulesetVersion())
                .param("features", json.writeValueAsString(d.features()))
                .param("degraded", d.degraded()).param("amount", tx.amountMinor()).param("currency", tx.currency())
                .param("merchant", tx.merchantName()).param("mcc", tx.merchantCategory())
                .param("country", tx.country())
                .param("occurredAt", Timestamp.from(tx.occurredAt()))
                .param("receivedAt", Timestamp.from(tx.receivedAt()))
                .param("decidedAt", Timestamp.from(d.decidedAt()))
                .update() == 1;
    }

    public void insertShadow(UUID transactionId, Evaluation shadow, Evaluation live, Instant at) {
        jdbc.sql("""
                INSERT INTO shadow_decisions (transaction_id, ruleset_version, outcome, score, reason_codes,
                  live_version, live_outcome, live_score, decided_at)
                VALUES (:txId, :version, :outcome, :score, string_to_array(:reasons, ','), :liveVersion,
                  :liveOutcome, :liveScore, :at)
                ON CONFLICT DO NOTHING
                """)
                .param("txId", transactionId).param("version", shadow.rulesetVersion())
                .param("outcome", shadow.outcome().name()).param("score", shadow.score())
                .param("reasons", String.join(",", shadow.reasonCodes()))
                .param("liveVersion", live.rulesetVersion()).param("liveOutcome", live.outcome().name())
                .param("liveScore", live.score()).param("at", Timestamp.from(at)).update();
    }

    public Optional<DecisionRecord> find(UUID transactionId) {
        return jdbc.sql("SELECT * FROM decisions WHERE transaction_id = :id").param("id", transactionId)
                .query(this::map).optional();
    }

    public List<DecisionRecord> recent(int limit, Outcome outcome) {
        if (outcome == null) {
            return jdbc.sql("SELECT * FROM decisions ORDER BY decided_at DESC LIMIT :l").param("l", limit)
                    .query(this::map).list();
        }
        return jdbc.sql("SELECT * FROM decisions WHERE outcome = :o ORDER BY decided_at DESC LIMIT :l")
                .param("o", outcome.name()).param("l", limit).query(this::map).list();
    }

    public Map<String, Long> outcomeCountsSince(Instant since) {
        Map<String, Long> m = new java.util.LinkedHashMap<>();
        jdbc.sql("SELECT outcome, count(*) FROM decisions WHERE decided_at >= :s GROUP BY outcome")
                .param("s", Timestamp.from(since))
                .query((rs, i) -> m.put(rs.getString(1), rs.getLong(2))).list();
        return m;
    }

    private DecisionRecord map(ResultSet rs, int i) throws SQLException {
        Array reasons = rs.getArray("reason_codes");
        return new DecisionRecord(
                rs.getObject("transaction_id", UUID.class), rs.getString("account_id"),
                Outcome.valueOf(rs.getString("outcome")), rs.getInt("score"),
                reasons == null ? List.of() : Arrays.stream((String[]) reasons.getArray()).filter(s -> !s.isEmpty()).toList(),
                json.readValue(rs.getString("triggered_rules"), new TypeReference<List<TriggeredRule>>() {
                }),
                rs.getInt("ruleset_version"),
                json.readValue(rs.getString("features"), new TypeReference<Map<String, Double>>() {
                }),
                rs.getBoolean("degraded"), rs.getLong("amount_minor"), rs.getString("currency"),
                rs.getString("merchant_name"), rs.getString("merchant_category"), rs.getString("country"),
                rs.getTimestamp("occurred_at").toInstant(), rs.getTimestamp("received_at").toInstant(),
                rs.getTimestamp("decided_at").toInstant(),
                rs.getTimestamp("decided_at").getTime() - rs.getTimestamp("received_at").getTime());
    }
}
