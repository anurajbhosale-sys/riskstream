package io.riskstream.risk.rules;

import io.riskstream.contracts.Outcome;
import io.riskstream.contracts.TransactionSubmitted;
import io.riskstream.contracts.TriggeredRule;
import io.riskstream.risk.features.FeatureVector;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Stateless, deterministic scoring: score = min(100, sum of weights of rules that fire).
 *
 * <p>Degraded mode (features unavailable): rules that need history are skipped, the reason code
 * {@code FEATURES_UNAVAILABLE} is always added, and amounts at or above the ruleset's
 * {@code degradedReviewAmountMinor} are sent to at least REVIEW. Stateless rules still run, so a high-risk
 * merchant or a very large amount can still be declined.
 */
public final class RuleEngine {

    public static final String FEATURES_UNAVAILABLE = "FEATURES_UNAVAILABLE";
    public static final String DEGRADED_AMOUNT_REVIEW = "DEGRADED_AMOUNT_REVIEW";

    public Evaluation evaluate(TransactionSubmitted tx, FeatureVector features, Ruleset ruleset) {
        boolean degraded = !features.available();
        List<TriggeredRule> hits = new ArrayList<>();
        int score = 0;
        for (RuleDefinition rule : ruleset.rules()) {
            if (degraded && rule.type().requiresFeatures()) {
                continue;
            }
            Optional<String> detail = rule.type().check(tx, features, new RuleType.Params(rule.params()));
            if (detail.isPresent()) {
                hits.add(new TriggeredRule(rule.code(), rule.weight(), detail.get()));
                score += rule.weight();
            }
        }
        score = Math.min(100, score);
        Outcome outcome = score >= ruleset.declineThreshold() ? Outcome.DECLINE
                : score >= ruleset.reviewThreshold() ? Outcome.REVIEW : Outcome.APPROVE;

        List<String> reasons = new ArrayList<>(hits.stream().map(TriggeredRule::code).toList());
        if (degraded) {
            reasons.add(FEATURES_UNAVAILABLE);
            if (tx.amountMinor() >= ruleset.degradedReviewAmountMinor() && outcome == Outcome.APPROVE) {
                outcome = Outcome.REVIEW;
                reasons.add(DEGRADED_AMOUNT_REVIEW);
            }
        }
        return new Evaluation(ruleset.version(), outcome, score, hits, reasons, degraded);
    }
}
