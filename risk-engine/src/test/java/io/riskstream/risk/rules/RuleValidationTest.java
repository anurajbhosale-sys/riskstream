package io.riskstream.risk.rules;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class RuleValidationTest {

    @Test
    void rejectsMissingParameter() {
        assertThatThrownBy(() -> new RuleDefinition("V", RuleType.VELOCITY, 10, Map.of("window", "1h")))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("max");
    }

    @Test
    void rejectsUnknownWindow() {
        assertThatThrownBy(() -> new RuleDefinition("V", RuleType.VELOCITY, 10, Map.of("window", "7d", "max", 1)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsBadCodeAndWeight() {
        assertThatThrownBy(() -> new RuleDefinition("lower", RuleType.HIGH_AMOUNT, 10, Map.of("minAmountMinor", 1)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new RuleDefinition("X", RuleType.HIGH_AMOUNT, 101, Map.of("minAmountMinor", 1)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsWrongParameterType() {
        assertThatThrownBy(() -> new RuleDefinition("X", RuleType.HIGH_AMOUNT, 10, Map.of("minAmountMinor", "lots")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsInvalidThresholdsAndDuplicateCodes() {
        var r = new RuleDefinition("X", RuleType.HIGH_AMOUNT, 10, Map.of("minAmountMinor", 1));
        assertThatThrownBy(() -> new Ruleset(1, "n", 80, 40, 0, List.of(r))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Ruleset(1, "n", 40, 80, 0, List.of(r, r)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void seedRulesetsAreValid() {
        assertThatCode(SeedRulesets::baseline).doesNotThrowAnyException();
        assertThatCode(SeedRulesets::candidate).doesNotThrowAnyException();
    }
}
