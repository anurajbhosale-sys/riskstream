package io.riskstream.cases.agent;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Deterministic, offline investigator used by default so the platform runs without an API key. It reasons like a
 * nearest-neighbour model over past analyst decisions and the triggered rules, and is always labelled
 * {@code stub} in storage, the UI and eval reports. It never reads the untrusted free text, so it cannot be
 * prompt-injected; the injection tests target the guardrails instead.
 */
public class StubInvestigationAgent implements InvestigationAgent {

    @Override
    public String provider() {
        return "stub";
    }

    @Override
    public String model() {
        return "deterministic-knn-v1";
    }

    @Override
    public AgentOutput investigate(CaseContext ctx, EvidenceLedger ledger) {
        List<EvidenceItem> rules = new ArrayList<>();
        List<EvidenceItem> similar = new ArrayList<>();
        for (EvidenceItem e : ledger.all()) {
            if (EvidenceItem.RULE.equals(e.type())) {
                rules.add(e);
            } else if (EvidenceItem.SIMILAR_CASE.equals(e.type()) && e.facts().get("analystDecision") != null) {
                similar.add(e);
            }
        }
        long rejected = similar.stream().filter(e -> "REJECTED".equals(e.facts().get("analystDecision"))).count();
        int n = similar.size();
        double rejectShare = n == 0 ? 0 : (double) rejected / n;

        Recommendation rec;
        double confidence;
        String basis;
        if (n >= 3 && rejectShare >= 0.6) {
            rec = Recommendation.REJECT;
            confidence = rejectShare;
            basis = "most similar precedents were confirmed fraud";
        } else if (n >= 3 && rejectShare <= 0.2) {
            rec = Recommendation.APPROVE;
            confidence = 1 - rejectShare;
            basis = "similar precedents were almost all legitimate";
        } else if ("DECLINE".equals(ctx.outcome())) {
            rec = Recommendation.REJECT;
            confidence = 0.6;
            basis = "precedents are inconclusive and the risk engine declined";
        } else {
            rec = Recommendation.ESCALATE;
            confidence = 0.5;
            basis = "precedents are inconclusive";
        }

        List<String> cited = new ArrayList<>();
        cited.add(ctx.transactionEvidenceId());
        rules.forEach(r -> cited.add(r.id()));
        similar.stream().limit(3).forEach(s -> cited.add(s.id()));

        String ruleText = rules.isEmpty() ? "no rules" : String.join(", ", rules.stream().map(EvidenceItem::title).toList());
        String precedents = n == 0 ? "No analyst-decided similar cases exist yet."
                : String.format(Locale.ROOT, "Of the %d most similar decided cases, %d were confirmed fraud.", n, rejected);
        String summary = String.format(Locale.ROOT,
                "Risk engine scored this transaction %d (%s) after %s fired. %s Recommendation %s because %s.",
                ctx.score(), ctx.outcome(), ruleText, precedents, rec, basis);
        return new AgentOutput(summary, cited, rec, Math.round(confidence * 100) / 100.0);
    }
}
