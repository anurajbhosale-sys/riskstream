package io.riskstream.risk.rules;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * An immutable, versioned set of rules plus the score thresholds that map a score to an outcome.
 *
 * @param degradedReviewAmountMinor when features are unavailable, amounts at or above this are sent to REVIEW
 *                                  at minimum (the rules that need history cannot run)
 */
public record Ruleset(int version, String name, int reviewThreshold, int declineThreshold,
                      long degradedReviewAmountMinor, List<RuleDefinition> rules) {

    public Ruleset {
        rules = List.copyOf(rules);
        if (reviewThreshold <= 0 || declineThreshold <= reviewThreshold || declineThreshold > 100) {
            throw new IllegalArgumentException("need 0 < reviewThreshold < declineThreshold <= 100");
        }
        Set<String> codes = new HashSet<>();
        for (RuleDefinition r : rules) {
            if (!codes.add(r.code())) {
                throw new IllegalArgumentException("duplicate rule code " + r.code());
            }
        }
    }
}
