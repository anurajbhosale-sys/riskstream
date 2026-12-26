package io.riskstream.cases.agent;

import java.util.List;

/** Structured output every agent must return. Validated by {@link OutputValidator} before it is stored. */
public record AgentOutput(String summary, List<String> evidenceIds, Recommendation recommendation, Double confidence) {

    public AgentOutput withConfidence(double c) {
        return new AgentOutput(summary, evidenceIds, recommendation, c);
    }
}
