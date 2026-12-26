package io.riskstream.risk.rules;

import java.util.Map;
import java.util.Objects;

/** One configured rule inside a ruleset. */
public record RuleDefinition(String code, RuleType type, int weight, Map<String, Object> params) {

    public RuleDefinition {
        Objects.requireNonNull(code, "code");
        Objects.requireNonNull(type, "type");
        if (!code.matches("[A-Z][A-Z0-9_]{0,63}")) {
            throw new IllegalArgumentException("rule code must be UPPER_SNAKE_CASE: " + code);
        }
        if (weight < 0 || weight > 100) {
            throw new IllegalArgumentException("weight must be 0..100 for " + code);
        }
        params = Map.copyOf(params);
        try {
            type.validate(new RuleType.Params(params));
        } catch (ClassCastException e) {
            throw new IllegalArgumentException("bad parameter type for " + code + ": " + e.getMessage());
        }
    }
}
