package io.riskstream.cases.cases;

import io.riskstream.contracts.RiskDecisionMade;
import io.riskstream.contracts.TriggeredRule;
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
public class CaseRepository {

    private final JdbcClient jdbc;
    private final JsonMapper json;

    public CaseRepository(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    /** @return the new case id, or empty if this transaction already has a case (redelivery). */
    public Optional<UUID> openIfAbsent(RiskDecisionMade d, Instant now) {
        UUID id = UUID.randomUUID();
        var tx = d.transaction();
        int n = jdbc.sql("""
                INSERT INTO cases (id, transaction_id, account_id, outcome, score, reason_codes, triggered_rules,
                  features, ruleset_version, degraded, amount_minor, currency, merchant_name, merchant_category,
                  country, device_id, description, occurred_at, opened_at, status, status_changed_at, embedding)
                VALUES (:id, :txId, :account, :outcome, :score, string_to_array(:reasons, ','), CAST(:rules AS jsonb),
                  CAST(:features AS jsonb), :version, :degraded, :amount, :currency, :merchant, :mcc, :country,
                  :device, :description, :occurredAt, :now, 'OPEN', :now, CAST(:embedding AS vector))
                ON CONFLICT (transaction_id) DO NOTHING
                """)
                .param("id", id).param("txId", d.transactionId()).param("account", d.accountId())
                .param("outcome", d.outcome().name()).param("score", d.score())
                .param("reasons", String.join(",", d.reasonCodes()))
                .param("rules", json.writeValueAsString(d.triggeredRules()))
                .param("features", json.writeValueAsString(d.features()))
                .param("version", d.rulesetVersion()).param("degraded", d.degraded())
                .param("amount", tx.amountMinor()).param("currency", tx.currency())
                .param("merchant", tx.merchantName()).param("mcc", tx.merchantCategory())
                .param("country", tx.country()).param("device", tx.deviceId()).param("description", tx.description())
                .param("occurredAt", Timestamp.from(tx.occurredAt())).param("now", Timestamp.from(now))
                .param("embedding", CaseEmbedding.toPgVector(CaseEmbedding.of(d)))
                .update();
        return n == 1 ? Optional.of(id) : Optional.empty();
    }

    public Optional<CaseRecord> find(UUID id) {
        return jdbc.sql("SELECT * FROM cases WHERE id = :id").param("id", id).query(this::map).optional();
    }

    public Optional<CaseRecord> findByTransaction(UUID txId) {
        return jdbc.sql("SELECT * FROM cases WHERE transaction_id = :id").param("id", txId).query(this::map).optional();
    }

    public List<CaseRecord> list(List<CaseStatus> statuses, int limit) {
        return jdbc.sql("SELECT * FROM cases WHERE status IN (:s) ORDER BY opened_at DESC LIMIT :l")
                .param("s", statuses.stream().map(Enum::name).toList()).param("l", limit).query(this::map).list();
    }

    /** Atomically claims an OPEN case for investigation. */
    public boolean claimForInvestigation(UUID id) {
        return jdbc.sql("""
                UPDATE cases SET status = 'INVESTIGATING', status_changed_at = now()
                WHERE id = :id AND status = 'OPEN'
                """).param("id", id).update() == 1;
    }

    public void markAwaitingReview(UUID id) {
        jdbc.sql("""
                UPDATE cases SET status = 'AWAITING_REVIEW', status_changed_at = now()
                WHERE id = :id AND status = 'INVESTIGATING'
                """).param("id", id).update();
    }

    /** @return false if the case was already decided (or does not exist). */
    public boolean decide(UUID id, CaseStatus decision, String analyst, String note, Instant at) {
        return jdbc.sql("""
                UPDATE cases SET status = :s, decided_by = :by, decided_at = :at, decision_note = :note,
                  status_changed_at = :at
                WHERE id = :id AND status NOT IN ('APPROVED', 'REJECTED')
                """).param("s", decision.name()).param("by", analyst).param("at", Timestamp.from(at))
                .param("note", note).param("id", id).update() == 1;
    }

    /** OPEN cases that were never picked up, and INVESTIGATING cases stuck (e.g. the pod died mid-call). */
    public List<UUID> staleForInvestigation(Instant openBefore, Instant stuckBefore) {
        jdbc.sql("UPDATE cases SET status = 'OPEN' WHERE status = 'INVESTIGATING' AND status_changed_at < :t")
                .param("t", Timestamp.from(stuckBefore)).update();
        return jdbc.sql("SELECT id FROM cases WHERE status = 'OPEN' AND opened_at < :t ORDER BY opened_at LIMIT 50")
                .param("t", Timestamp.from(openBefore)).query(UUID.class).list();
    }

    public Map<String, Long> countsByStatus() {
        Map<String, Long> m = new java.util.LinkedHashMap<>();
        for (CaseStatus s : CaseStatus.values()) {
            m.put(s.name(), 0L);
        }
        jdbc.sql("SELECT status, count(*) FROM cases GROUP BY status")
                .query((rs, i) -> m.put(rs.getString(1), rs.getLong(2))).list();
        return m;
    }

    private CaseRecord map(ResultSet rs, int i) throws SQLException {
        Array reasons = rs.getArray("reason_codes");
        return new CaseRecord(
                rs.getObject("id", UUID.class), rs.getObject("transaction_id", UUID.class),
                rs.getString("account_id"), rs.getString("outcome"), rs.getInt("score"),
                Arrays.stream((String[]) reasons.getArray()).filter(s -> !s.isEmpty()).toList(),
                json.readValue(rs.getString("triggered_rules"), new TypeReference<List<TriggeredRule>>() {
                }),
                json.readValue(rs.getString("features"), new TypeReference<Map<String, Double>>() {
                }),
                rs.getInt("ruleset_version"), rs.getBoolean("degraded"), rs.getLong("amount_minor"),
                rs.getString("currency"), rs.getString("merchant_name"), rs.getString("merchant_category"),
                rs.getString("country"), rs.getString("device_id"), rs.getString("description"),
                rs.getTimestamp("occurred_at").toInstant(), rs.getTimestamp("opened_at").toInstant(),
                CaseStatus.valueOf(rs.getString("status")), rs.getTimestamp("status_changed_at").toInstant(),
                rs.getString("decided_by"),
                rs.getTimestamp("decided_at") == null ? null : rs.getTimestamp("decided_at").toInstant(),
                rs.getString("decision_note"));
    }
}
