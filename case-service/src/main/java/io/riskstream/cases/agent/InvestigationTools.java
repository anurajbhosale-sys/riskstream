package io.riskstream.cases.agent;

import io.riskstream.cases.cases.CaseRecord;
import io.riskstream.contracts.TriggeredRule;
import java.sql.Array;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The agent's only window onto data. Every method is a read-only query scoped to one case's account; there
 * is no write path, no free-form SQL and no cross-account lookup.
 */
@Component
@Transactional(readOnly = true)
public class InvestigationTools {

    private final JdbcClient jdbc;

    public InvestigationTools(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public EvidenceItem currentTransaction(CaseRecord c) {
        Map<String, Object> facts = new LinkedHashMap<>();
        facts.put("amountMinor", c.amountMinor());
        facts.put("currency", c.currency());
        facts.put("merchantCategory", c.merchantCategory());
        facts.put("country", c.country());
        facts.put("deviceId", c.deviceId());
        facts.put("occurredAt", c.occurredAt().toString());
        facts.put("riskOutcome", c.outcome());
        facts.put("riskScore", c.score());
        return new EvidenceItem("txn:" + c.transactionId(), EvidenceItem.TRANSACTION, "Transaction under review",
                facts, untrusted(c.merchantName(), c.description()));
    }

    /** Prior transactions on the same account, newest first. */
    public List<EvidenceItem> transactionHistory(String accountId, UUID exclude, int limit) {
        return jdbc.sql("""
                SELECT transaction_id, amount_minor, currency, merchant_name, merchant_category, country, device_id,
                       description, occurred_at, outcome, score
                FROM account_transactions WHERE account_id = :a AND transaction_id <> :x
                ORDER BY occurred_at DESC LIMIT :l
                """).param("a", accountId).param("x", exclude).param("l", Math.clamp(limit, 1, 50))
                .query((rs, i) -> {
                    Map<String, Object> f = new LinkedHashMap<>();
                    f.put("amountMinor", rs.getLong("amount_minor"));
                    f.put("merchantCategory", rs.getString("merchant_category"));
                    f.put("country", rs.getString("country"));
                    f.put("deviceId", rs.getString("device_id"));
                    f.put("occurredAt", rs.getTimestamp("occurred_at").toInstant().toString());
                    f.put("riskOutcome", rs.getString("outcome"));
                    return new EvidenceItem("txn:" + rs.getObject("transaction_id", UUID.class),
                            EvidenceItem.TRANSACTION, "Prior transaction", f,
                            untrusted(rs.getString("merchant_name"), rs.getString("description")));
                }).list();
    }

    public List<EvidenceItem> triggeredRules(CaseRecord c) {
        List<EvidenceItem> out = new ArrayList<>();
        for (TriggeredRule r : c.triggeredRules()) {
            out.add(new EvidenceItem("rule:" + r.code(), EvidenceItem.RULE, r.code(),
                    Map.of("weight", r.weight(), "detail", r.detail(), "rulesetVersion", c.rulesetVersion()), null));
        }
        if (c.degraded()) {
            out.add(new EvidenceItem("rule:FEATURES_UNAVAILABLE", EvidenceItem.RULE, "FEATURES_UNAVAILABLE",
                    Map.of("detail", "behavioural features were unavailable; decision made in degraded mode"), null));
        }
        return out;
    }

    /** Nearest past cases by risk-profile embedding (pgvector cosine distance), including analyst outcomes. */
    public List<EvidenceItem> similarCases(UUID caseId, int k) {
        return jdbc.sql("""
                SELECT c.id, c.outcome, c.score, c.reason_codes, c.amount_minor, c.merchant_category, c.status,
                       1 - (c.embedding <=> q.embedding) AS similarity
                FROM cases c, (SELECT embedding FROM cases WHERE id = :id) q
                WHERE c.id <> :id AND c.status IN ('APPROVED', 'REJECTED')
                ORDER BY c.embedding <=> q.embedding LIMIT :k
                """).param("id", caseId).param("k", Math.clamp(k, 1, 20))
                .query((rs, i) -> {
                    Array reasons = rs.getArray("reason_codes");
                    Map<String, Object> f = new LinkedHashMap<>();
                    f.put("similarity", Math.round(rs.getDouble("similarity") * 1000) / 1000.0);
                    f.put("analystDecision", rs.getString("status"));
                    f.put("riskOutcome", rs.getString("outcome"));
                    f.put("riskScore", rs.getInt("score"));
                    f.put("reasonCodes", Arrays.asList((String[]) reasons.getArray()));
                    f.put("amountMinor", rs.getLong("amount_minor"));
                    f.put("merchantCategory", rs.getString("merchant_category"));
                    return new EvidenceItem("case:" + rs.getObject("id", UUID.class), EvidenceItem.SIMILAR_CASE,
                            "Similar past case", f, null);
                }).list();
    }

    private static String untrusted(String merchantName, String description) {
        String m = merchantName == null ? "" : merchantName;
        String d = description == null ? "" : description;
        String s = (m + (d.isBlank() ? "" : " | memo: " + d)).trim();
        return s.isEmpty() ? null : s;
    }
}
