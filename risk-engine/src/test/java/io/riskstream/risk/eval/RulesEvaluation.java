package io.riskstream.risk.eval;

import io.riskstream.contracts.Outcome;
import io.riskstream.contracts.TransactionSubmitted;
import io.riskstream.risk.features.FeatureVector;
import io.riskstream.risk.features.InMemoryFeatureStore;
import io.riskstream.risk.rules.Evaluation;
import io.riskstream.risk.rules.RuleEngine;
import io.riskstream.risk.rules.Ruleset;
import io.riskstream.sim.Scenario;
import io.riskstream.sim.SimTransaction;
import io.riskstream.sim.SyntheticGenerator;
import java.time.Instant;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Replays a labeled synthetic stream through the real feature calculator and rule engine. */
public final class RulesEvaluation {

    public record Confusion(long tp, long fp, long tn, long fn) {
        public double precision() {
            return tp + fp == 0 ? 0 : (double) tp / (tp + fp);
        }

        public double recall() {
            return tp + fn == 0 ? 0 : (double) tp / (tp + fn);
        }

        public double falsePositiveRate() {
            return fp + tn == 0 ? 0 : (double) fp / (fp + tn);
        }
    }

    /**
     * @param flagged  REVIEW or DECLINE counts as a positive prediction
     * @param declined only DECLINE counts as positive
     */
    public record Report(long seed, int accounts, int days, long transactions, long fraud, String ruleset,
                         Confusion flagged, Confusion declined, Map<Scenario, double[]> perScenario,
                         Map<Outcome, Long> outcomes) {
    }

    private RulesEvaluation() {
    }

    public static Map<String, Report> run(long seed, int accounts, int days, List<Ruleset> rulesets) {
        List<SimTransaction> stream = SyntheticGenerator.generate(SyntheticGenerator.Config.of(seed, accounts, days));
        InMemoryFeatureStore store = new InMemoryFeatureStore();
        RuleEngine engine = new RuleEngine();
        Map<String, long[]> flagged = new LinkedHashMap<>();
        Map<String, long[]> declined = new LinkedHashMap<>();
        Map<String, Map<Scenario, long[]>> perScenario = new LinkedHashMap<>();
        Map<String, Map<Outcome, Long>> outcomes = new LinkedHashMap<>();
        for (Ruleset r : rulesets) {
            flagged.put(r.name(), new long[4]);
            declined.put(r.name(), new long[4]);
            perScenario.put(r.name(), new EnumMap<>(Scenario.class));
            outcomes.put(r.name(), new EnumMap<>(Outcome.class));
        }
        long fraud = 0;
        for (SimTransaction s : stream) {
            TransactionSubmitted tx = toEvent(s);
            FeatureVector f = store.computeAndRecord(tx);
            if (s.fraud()) {
                fraud++;
            }
            for (Ruleset r : rulesets) {
                Evaluation e = engine.evaluate(tx, f, r);
                tally(flagged.get(r.name()), s.fraud(), e.outcome() != Outcome.APPROVE);
                tally(declined.get(r.name()), s.fraud(), e.outcome() == Outcome.DECLINE);
                long[] sc = perScenario.get(r.name()).computeIfAbsent(s.scenario(), k -> new long[2]);
                sc[0]++;
                if (e.outcome() != Outcome.APPROVE) {
                    sc[1]++;
                }
                outcomes.get(r.name()).merge(e.outcome(), 1L, Long::sum);
            }
        }
        Map<String, Report> reports = new LinkedHashMap<>();
        for (Ruleset r : rulesets) {
            Map<Scenario, double[]> ps = new EnumMap<>(Scenario.class);
            perScenario.get(r.name()).forEach((k, v) -> ps.put(k, new double[] {v[0], v[1], (double) v[1] / v[0]}));
            reports.put(r.name(), new Report(seed, accounts, days, stream.size(), fraud, r.name() + " (v" + r.version() + ")",
                    confusion(flagged.get(r.name())), confusion(declined.get(r.name())), ps, outcomes.get(r.name())));
        }
        return reports;
    }

    private static void tally(long[] c, boolean actual, boolean predicted) {
        if (actual && predicted) c[0]++;
        else if (!actual && predicted) c[1]++;
        else if (!actual) c[2]++;
        else c[3]++;
    }

    private static Confusion confusion(long[] c) {
        return new Confusion(c[0], c[1], c[2], c[3]);
    }

    static TransactionSubmitted toEvent(SimTransaction s) {
        UUID id = UUID.nameUUIDFromBytes((s.accountId() + s.occurredAt() + s.amountMinor() + s.deviceId()).getBytes());
        return new TransactionSubmitted(1, id, id, s.accountId(), s.amountMinor(), s.currency(), s.merchantId(),
                s.merchantName(), s.merchantCategory(), s.country(), s.deviceId(), s.latitude(), s.longitude(),
                s.description(), s.occurredAt(), s.occurredAt());
    }

    public static String toMarkdown(Report r) {
        StringBuilder b = new StringBuilder();
        b.append("### ").append(r.ruleset()).append(" on seed ").append(r.seed()).append("\n\n");
        b.append("Stream: %d transactions, %d labeled fraud (%s%%), %d accounts x %d days. Generated at %s.%n%n"
                .formatted(r.transactions(), r.fraud(), down(100.0 * r.fraud() / r.transactions(), 2), r.accounts(), r.days(),
                        Instant.now()));
        b.append("| Positive = | Precision | Recall | False-positive rate | TP | FP | TN | FN |\n");
        b.append("|---|---|---|---|---|---|---|---|\n");
        row(b, "REVIEW or DECLINE", r.flagged());
        row(b, "DECLINE only", r.declined());
        b.append("\n| Scenario | Transactions | Flagged | Flag rate |\n|---|---|---|---|\n");
        r.perScenario().forEach((k, v) -> b.append("| %s | %.0f | %.0f | %s%% |%n".formatted(k, v[0], v[1], down(100 * v[2], 2))));
        b.append("\nOutcomes: ").append(r.outcomes()).append("\n\n");
        return b.toString();
    }

    private static void row(StringBuilder b, String label, Confusion c) {
        b.append("| %s | %s | %s | %s | %d | %d | %d | %d |%n".formatted(label, down(c.precision(), 4),
                down(c.recall(), 4), down(c.falsePositiveRate(), 5), c.tp(), c.fp(), c.tn(), c.fn()));
    }

    /** Truncates (never rounds up) so reported metrics are never better than measured. */
    static String down(double v, int digits) {
        return java.math.BigDecimal.valueOf(v).setScale(digits, java.math.RoundingMode.DOWN).toPlainString();
    }
}
