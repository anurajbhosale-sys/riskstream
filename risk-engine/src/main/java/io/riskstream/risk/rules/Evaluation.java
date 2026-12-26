package io.riskstream.risk.rules;

import io.riskstream.contracts.Outcome;
import io.riskstream.contracts.TriggeredRule;
import java.util.List;

/** Result of evaluating one transaction against one ruleset. */
public record Evaluation(int rulesetVersion, Outcome outcome, int score, List<TriggeredRule> triggered,
                         List<String> reasonCodes, boolean degraded) {

    public Evaluation {
        triggered = List.copyOf(triggered);
        reasonCodes = List.copyOf(reasonCodes);
    }
}
