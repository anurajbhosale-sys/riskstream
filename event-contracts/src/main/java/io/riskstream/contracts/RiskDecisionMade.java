package io.riskstream.contracts;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Emitted by risk-engine (through its outbox) for every live decision. Shadow decisions are never published.
 *
 * @param transaction    the evaluated transaction, embedded so consumers need no synchronous lookup
 * @param score          0-100, sum of triggered rule weights (capped)
 * @param reasonCodes    codes of rules that fired, plus system codes such as {@code FEATURES_UNAVAILABLE}
 * @param triggeredRules the rules that fired, with weights and explanations
 * @param rulesetVersion version of the live ruleset that produced the outcome
 * @param features       feature values the rules saw (empty when features were unavailable)
 * @param degraded       true when Redis features were unavailable and the degraded policy applied
 */
public record RiskDecisionMade(
        int schemaVersion,
        UUID eventId,
        UUID transactionId,
        String accountId,
        Outcome outcome,
        int score,
        List<String> reasonCodes,
        List<TriggeredRule> triggeredRules,
        int rulesetVersion,
        Map<String, Double> features,
        boolean degraded,
        TransactionSubmitted transaction,
        Instant decidedAt) {

    public static final int CURRENT_SCHEMA_VERSION = 1;
    public static final String EVENT_TYPE = "RiskDecisionMade";

    public RiskDecisionMade {
        Objects.requireNonNull(eventId, "eventId");
        Objects.requireNonNull(transactionId, "transactionId");
        Objects.requireNonNull(outcome, "outcome");
        reasonCodes = List.copyOf(reasonCodes);
        triggeredRules = List.copyOf(triggeredRules);
        features = Map.copyOf(features);
    }
}
