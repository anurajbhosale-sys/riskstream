package io.riskstream.risk.decision;

import io.riskstream.contracts.Outcome;
import io.riskstream.contracts.TriggeredRule;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** A stored live decision, as served by the query API. */
public record DecisionRecord(
        UUID transactionId,
        String accountId,
        Outcome outcome,
        int score,
        List<String> reasonCodes,
        List<TriggeredRule> triggeredRules,
        int rulesetVersion,
        Map<String, Double> features,
        boolean degraded,
        long amountMinor,
        String currency,
        String merchantName,
        String merchantCategory,
        String country,
        Instant occurredAt,
        Instant receivedAt,
        Instant decidedAt) {

    public long latencyMillis() {
        return decidedAt.toEpochMilli() - receivedAt.toEpochMilli();
    }
}
