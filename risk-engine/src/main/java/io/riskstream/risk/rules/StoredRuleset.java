package io.riskstream.risk.rules;

import java.time.Instant;

public record StoredRuleset(Ruleset ruleset, RulesetStatus status, String createdBy, Instant createdAt,
                            Instant statusChangedAt, String notes) {
}
