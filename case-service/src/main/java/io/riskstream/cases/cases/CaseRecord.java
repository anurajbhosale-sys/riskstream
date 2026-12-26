package io.riskstream.cases.cases;

import io.riskstream.contracts.TriggeredRule;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public record CaseRecord(
        UUID id,
        UUID transactionId,
        String accountId,
        String outcome,
        int score,
        List<String> reasonCodes,
        List<TriggeredRule> triggeredRules,
        Map<String, Double> features,
        int rulesetVersion,
        boolean degraded,
        long amountMinor,
        String currency,
        String merchantName,
        String merchantCategory,
        String country,
        String deviceId,
        String description,
        Instant occurredAt,
        Instant openedAt,
        CaseStatus status,
        Instant statusChangedAt,
        String decidedBy,
        Instant decidedAt,
        String decisionNote) {
}
