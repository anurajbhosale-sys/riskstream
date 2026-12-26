package io.riskstream.risk.rules;

import static org.assertj.core.api.Assertions.assertThat;

import io.riskstream.contracts.Outcome;
import io.riskstream.risk.features.FeatureVector;
import io.riskstream.risk.support.Events;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class RuleEngineTest {

    final RuleEngine engine = new RuleEngine();

    static FeatureVector features(int v1h, double z, boolean newDevice, double km, double speed) {
        return new FeatureVector(true, 10, v1h, v1h, 2000, z, newDevice, -1, km, speed);
    }

    static final FeatureVector QUIET = features(0, 0, false, 1, 1);

    Ruleset ruleset(RuleDefinition... rules) {
        return new Ruleset(9, "test", 40, 80, 50_000, List.of(rules));
    }

    @Test
    void approvesWhenNothingFires() {
        Evaluation e = engine.evaluate(Events.tx().build(), QUIET, SeedRulesets.baseline());
        assertThat(e.outcome()).isEqualTo(Outcome.APPROVE);
        assertThat(e.score()).isZero();
        assertThat(e.reasonCodes()).isEmpty();
        assertThat(e.rulesetVersion()).isEqualTo(1);
    }

    @Test
    void scoreIsSumOfWeightsAndMapsToThresholds() {
        var rs = ruleset(
                new RuleDefinition("A", RuleType.HIGH_AMOUNT, 30, Map.of("minAmountMinor", 100)),
                new RuleDefinition("B", RuleType.MERCHANT_CATEGORY, 20, Map.of("categories", List.of("7995"))));
        assertThat(engine.evaluate(Events.tx().amount(500).build(), QUIET, rs).outcome()).isEqualTo(Outcome.APPROVE);
        Evaluation both = engine.evaluate(Events.tx().amount(500).mcc("7995").build(), QUIET, rs);
        assertThat(both.score()).isEqualTo(50);
        assertThat(both.outcome()).isEqualTo(Outcome.REVIEW);
        assertThat(both.reasonCodes()).containsExactly("A", "B");
        assertThat(both.triggered()).extracting(t -> t.detail()).allMatch(d -> !d.isBlank());
    }

    @Test
    void scoreIsCappedAt100AndDeclines() {
        var rs = ruleset(
                new RuleDefinition("A", RuleType.HIGH_AMOUNT, 70, Map.of("minAmountMinor", 1)),
                new RuleDefinition("B", RuleType.HIGH_AMOUNT, 70, Map.of("minAmountMinor", 1)));
        Evaluation e = engine.evaluate(Events.tx().build(), QUIET, rs);
        assertThat(e.score()).isEqualTo(100);
        assertThat(e.outcome()).isEqualTo(Outcome.DECLINE);
    }

    @Test
    void velocityRule() {
        var rs = ruleset(new RuleDefinition("V", RuleType.VELOCITY, 50, Map.of("window", "1h", "max", 5)));
        assertThat(engine.evaluate(Events.tx().build(), features(5, 0, false, 0, 0), rs).reasonCodes()).isEmpty();
        assertThat(engine.evaluate(Events.tx().build(), features(6, 0, false, 0, 0), rs).reasonCodes())
                .containsExactly("V");
    }

    @Test
    void smallAmountBurstRule() {
        var rs = ruleset(new RuleDefinition("S", RuleType.SMALL_AMOUNT_BURST, 50,
                Map.of("maxAmountMinor", 500, "minVelocity1h", 2)));
        assertThat(engine.evaluate(Events.tx().amount(300).build(), features(2, 0, false, 0, 0), rs).score())
                .isEqualTo(50);
        assertThat(engine.evaluate(Events.tx().amount(900).build(), features(2, 0, false, 0, 0), rs).score()).isZero();
        assertThat(engine.evaluate(Events.tx().amount(300).build(), features(1, 0, false, 0, 0), rs).score()).isZero();
    }

    @Test
    void amountDeviationRule() {
        var rs = ruleset(new RuleDefinition("Z", RuleType.AMOUNT_DEVIATION, 45, Map.of("minZScore", 4.0)));
        assertThat(engine.evaluate(Events.tx().build(), features(0, 3.9, false, 0, 0), rs).score()).isZero();
        assertThat(engine.evaluate(Events.tx().build(), features(0, 4.0, false, 0, 0), rs).score()).isEqualTo(45);
    }

    @Test
    void newAndRecentDeviceRules() {
        var rs = ruleset(new RuleDefinition("N", RuleType.NEW_DEVICE, 40, Map.of("minAmountMinor", 1000)),
                new RuleDefinition("R", RuleType.RECENT_DEVICE, 40, Map.of("maxDeviceAgeHours", 24)));
        assertThat(engine.evaluate(Events.tx().amount(999).build(), features(0, 0, true, 0, 0), rs).score()).isZero();
        assertThat(engine.evaluate(Events.tx().amount(1000).build(), features(0, 0, true, 0, 0), rs).reasonCodes())
                .containsExactly("N");
        var recent = new FeatureVector(true, 10, 0, 0, 2000, 0, false, 3.5, 0, 0);
        assertThat(engine.evaluate(Events.tx().build(), recent, rs).reasonCodes()).containsExactly("R");
        var old = new FeatureVector(true, 10, 0, 0, 2000, 0, false, 48, 0, 0);
        assertThat(engine.evaluate(Events.tx().build(), old, rs).reasonCodes()).isEmpty();
    }

    @Test
    void impossibleTravelRule() {
        var rs = ruleset(new RuleDefinition("T", RuleType.IMPOSSIBLE_TRAVEL, 60,
                Map.of("maxSpeedKmh", 900, "minDistanceKm", 500)));
        assertThat(engine.evaluate(Events.tx().build(), features(0, 0, false, 5000, 10_000), rs).outcome())
                .isEqualTo(Outcome.REVIEW);
        assertThat(engine.evaluate(Events.tx().build(), features(0, 0, false, 5000, 800), rs).score()).isZero();
        assertThat(engine.evaluate(Events.tx().build(), features(0, 0, false, 100, 5000), rs).score())
                .as("short hops are GPS noise, not travel").isZero();
    }

    @Test
    void degradedModeSkipsStatefulRulesAndFlagsTheDecision() {
        Evaluation e = engine.evaluate(Events.tx().amount(1_000).build(), FeatureVector.unavailable(),
                SeedRulesets.baseline());
        assertThat(e.degraded()).isTrue();
        assertThat(e.outcome()).isEqualTo(Outcome.APPROVE);
        assertThat(e.reasonCodes()).containsExactly(RuleEngine.FEATURES_UNAVAILABLE);
    }

    @Test
    void degradedModeSendsLargeAmountsToReview() {
        Evaluation e = engine.evaluate(Events.tx().amount(50_000).build(), FeatureVector.unavailable(),
                SeedRulesets.baseline());
        assertThat(e.outcome()).isEqualTo(Outcome.REVIEW);
        assertThat(e.reasonCodes()).contains(RuleEngine.FEATURES_UNAVAILABLE, RuleEngine.DEGRADED_AMOUNT_REVIEW);
    }

    @Test
    void degradedModeStillRunsStatelessRules() {
        var rs = new Ruleset(5, "t", 40, 80, 50_000, List.of(
                new RuleDefinition("BIG", RuleType.HIGH_AMOUNT, 60, Map.of("minAmountMinor", 100_000)),
                new RuleDefinition("MCC", RuleType.MERCHANT_CATEGORY, 30, Map.of("categories", List.of("7995"))),
                new RuleDefinition("VEL", RuleType.VELOCITY, 90, Map.of("window", "1h", "max", 0))));
        Evaluation e = engine.evaluate(Events.tx().amount(200_000).mcc("7995").build(), FeatureVector.unavailable(), rs);
        assertThat(e.outcome()).isEqualTo(Outcome.DECLINE);
        assertThat(e.reasonCodes()).containsExactly("BIG", "MCC", RuleEngine.FEATURES_UNAVAILABLE);
    }

    @Test
    void evaluationIsDeterministic() {
        var tx = Events.tx().amount(150_000).mcc("6051").build();
        var f = features(7, 6, true, 3000, 5000);
        assertThat(engine.evaluate(tx, f, SeedRulesets.candidate()))
                .isEqualTo(engine.evaluate(tx, f, SeedRulesets.candidate()));
    }
}
