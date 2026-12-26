package io.riskstream.risk.rules;

import java.util.List;
import java.util.Map;

/**
 * The rulesets installed on first start (see {@code RulesetSeeder}) and used by the offline evaluation.
 * Thresholds were tuned on generator seed 42 only; seed 1337 is held out for reporting.
 */
public final class SeedRulesets {

    private SeedRulesets() {
    }

    /** Live ruleset v1. */
    public static Ruleset baseline() {
        return new Ruleset(1, "baseline", 40, 80, 50_000, List.of(
                new RuleDefinition("HIGH_AMOUNT", RuleType.HIGH_AMOUNT, 30, Map.of("minAmountMinor", 100_000)),
                new RuleDefinition("RISKY_MERCHANT", RuleType.MERCHANT_CATEGORY, 20,
                        Map.of("categories", List.of("7995", "6051", "5947"))),
                new RuleDefinition("VELOCITY_1H", RuleType.VELOCITY, 40, Map.of("window", "1h", "max", 5)),
                new RuleDefinition("AMOUNT_DEVIATION", RuleType.AMOUNT_DEVIATION, 35, Map.of("minZScore", 4.0)),
                new RuleDefinition("NEW_DEVICE", RuleType.NEW_DEVICE, 15, Map.of("minAmountMinor", 0)),
                new RuleDefinition("IMPOSSIBLE_TRAVEL", RuleType.IMPOSSIBLE_TRAVEL, 60,
                        Map.of("maxSpeedKmh", 900, "minDistanceKm", 500))));
    }

    /** Candidate ruleset v2, installed in shadow mode. */
    public static Ruleset candidate() {
        return new Ruleset(2, "candidate-card-testing", 40, 80, 50_000, List.of(
                new RuleDefinition("HIGH_AMOUNT", RuleType.HIGH_AMOUNT, 30, Map.of("minAmountMinor", 100_000)),
                new RuleDefinition("RISKY_MERCHANT", RuleType.MERCHANT_CATEGORY, 20,
                        Map.of("categories", List.of("7995", "6051", "5947"))),
                new RuleDefinition("VELOCITY_1H", RuleType.VELOCITY, 40, Map.of("window", "1h", "max", 5)),
                new RuleDefinition("SMALL_AMOUNT_BURST", RuleType.SMALL_AMOUNT_BURST, 30,
                        Map.of("maxAmountMinor", 500, "minVelocity1h", 2)),
                new RuleDefinition("AMOUNT_DEVIATION", RuleType.AMOUNT_DEVIATION, 35, Map.of("minZScore", 4.0)),
                new RuleDefinition("NEW_DEVICE", RuleType.NEW_DEVICE, 15, Map.of("minAmountMinor", 0)),
                new RuleDefinition("NEW_DEVICE_HIGH_VALUE", RuleType.NEW_DEVICE, 25, Map.of("minAmountMinor", 50_000)),
                new RuleDefinition("RECENT_DEVICE", RuleType.RECENT_DEVICE, 15, Map.of("maxDeviceAgeHours", 24)),
                new RuleDefinition("IMPOSSIBLE_TRAVEL", RuleType.IMPOSSIBLE_TRAVEL, 60,
                        Map.of("maxSpeedKmh", 900, "minDistanceKm", 500))));
    }
}
