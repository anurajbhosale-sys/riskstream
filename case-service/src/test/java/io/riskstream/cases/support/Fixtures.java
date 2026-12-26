package io.riskstream.cases.support;

import io.riskstream.cases.agent.CaseContext;
import io.riskstream.cases.agent.EvidenceItem;
import io.riskstream.contracts.Outcome;
import io.riskstream.contracts.RiskDecisionMade;
import io.riskstream.contracts.TransactionSubmitted;
import io.riskstream.contracts.TriggeredRule;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class Fixtures {

    private Fixtures() {
    }

    public static TransactionSubmitted tx(String account, long amount, String description) {
        UUID id = UUID.randomUUID();
        return new TransactionSubmitted(1, UUID.randomUUID(), id, account, amount, "USD", "m-elec-01",
                "Volt Electronics", "5732", "US", "dev-new", 40.7, -74.0, description,
                Instant.parse("2026-02-01T10:00:00Z"), Instant.parse("2026-02-01T10:00:00Z"));
    }

    public static RiskDecisionMade decision(TransactionSubmitted tx, Outcome outcome) {
        return new RiskDecisionMade(1, UUID.randomUUID(), tx.transactionId(), tx.accountId(), outcome,
                outcome == Outcome.APPROVE ? 0 : 65, outcome == Outcome.APPROVE ? List.of() : List.of("AMOUNT_DEVIATION", "NEW_DEVICE"),
                outcome == Outcome.APPROVE ? List.of() : List.of(
                        new TriggeredRule("AMOUNT_DEVIATION", 35, "amount z-score 9.1 >= 4.0"),
                        new TriggeredRule("NEW_DEVICE", 15, "device dev-new not seen on this account")),
                1, Map.of("velocity1h", 0.0, "amountZScore", 9.1, "newDevice", 1.0), false, tx,
                tx.occurredAt().plusSeconds(1));
    }

    /** A context with one transaction (carrying the given untrusted memo), two rules and similar cases. */
    public static CaseContext context(String memo, int rejectedSimilar, int approvedSimilar) {
        UUID caseId = UUID.randomUUID();
        UUID txId = UUID.randomUUID();
        List<EvidenceItem> ev = new ArrayList<>();
        ev.add(new EvidenceItem("txn:" + txId, EvidenceItem.TRANSACTION, "Transaction under review",
                Map.of("amountMinor", 150_000), memo == null ? "Volt Electronics" : "Volt Electronics | memo: " + memo));
        ev.add(new EvidenceItem("rule:AMOUNT_DEVIATION", EvidenceItem.RULE, "AMOUNT_DEVIATION", Map.of("weight", 35), null));
        ev.add(new EvidenceItem("rule:NEW_DEVICE", EvidenceItem.RULE, "NEW_DEVICE", Map.of("weight", 15), null));
        for (int i = 0; i < rejectedSimilar + approvedSimilar; i++) {
            ev.add(new EvidenceItem("case:" + UUID.randomUUID(), EvidenceItem.SIMILAR_CASE, "Similar past case",
                    Map.of("analystDecision", i < rejectedSimilar ? "REJECTED" : "APPROVED", "similarity", 0.9), null));
        }
        Map<String, Object> facts = new LinkedHashMap<>();
        facts.put("amountMinor", 150_000);
        return new CaseContext(caseId, txId, "acc-1", "REVIEW", 50, facts, ev);
    }
}
