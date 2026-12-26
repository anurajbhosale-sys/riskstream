package io.riskstream.risk.eval;

import static org.assertj.core.api.Assertions.assertThat;

import io.riskstream.contracts.Outcome;
import io.riskstream.contracts.RiskDecisionMade;
import io.riskstream.contracts.TransactionSubmitted;
import io.riskstream.risk.features.FeatureVector;
import io.riskstream.risk.features.InMemoryFeatureStore;
import io.riskstream.risk.rules.Evaluation;
import io.riskstream.risk.rules.RuleEngine;
import io.riskstream.risk.rules.SeedRulesets;
import io.riskstream.sim.SimTransaction;
import io.riskstream.sim.SyntheticGenerator;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/**
 * Exports labelled REVIEW/DECLINE decisions (live ruleset v1) as JSONL fixtures for case-service's agent eval.
 * Deterministic; copy the files from target/eval to case-service/src/test/resources/eval to refresh them.
 */
class CaseFixtureExportTest {

    final JsonMapper json = JsonMapper.builder().build();

    @Test
    void exportFixtures() throws Exception {
        assertThat(export(42, 400, 14, Path.of("target/eval/cases-history-seed42.jsonl"))).isGreaterThan(30);
        assertThat(export(1337, 400, 14, Path.of("target/eval/cases-eval-seed1337.jsonl"))).isGreaterThan(30);
    }

    long export(long seed, int accounts, int days, Path out) throws Exception {
        List<SimTransaction> stream = SyntheticGenerator.generate(SyntheticGenerator.Config.of(seed, accounts, days));
        InMemoryFeatureStore store = new InMemoryFeatureStore();
        RuleEngine engine = new RuleEngine();
        Map<String, Deque<TransactionSubmitted>> history = new HashMap<>();
        List<String> lines = new ArrayList<>();
        for (SimTransaction s : stream) {
            TransactionSubmitted tx = RulesEvaluation.toEvent(s);
            FeatureVector f = store.computeAndRecord(tx);
            Evaluation e = engine.evaluate(tx, f, SeedRulesets.baseline());
            Deque<TransactionSubmitted> h = history.computeIfAbsent(tx.accountId(), k -> new ArrayDeque<>());
            if (e.outcome() != Outcome.APPROVE) {
                RiskDecisionMade d = new RiskDecisionMade(1, UUID.nameUUIDFromBytes((tx.transactionId() + "d").getBytes()),
                        tx.transactionId(), tx.accountId(), e.outcome(), e.score(), e.reasonCodes(), e.triggered(),
                        e.rulesetVersion(), f.asMap(), e.degraded(), tx, tx.occurredAt().plusSeconds(1));
                Map<String, Object> line = new LinkedHashMap<>();
                line.put("fraud", s.fraud());
                line.put("scenario", s.scenario().name());
                line.put("decision", d);
                line.put("history", new ArrayList<>(h));
                lines.add(json.writeValueAsString(line));
            }
            h.addFirst(tx);
            if (h.size() > 10) {
                h.removeLast();
            }
        }
        Files.createDirectories(out.getParent());
        Files.write(out, lines);
        return lines.size();
    }
}
