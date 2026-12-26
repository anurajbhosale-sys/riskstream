package io.riskstream.cases.agent;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

/** Schema and grounding checks applied to every agent output, whatever produced it. */
public final class OutputValidator {

    static final int MIN_SUMMARY = 20;
    static final int MAX_SUMMARY = 2000;
    static final int MAX_EVIDENCE = 20;

    private OutputValidator() {
    }

    /** @return violations; empty means the output may be stored and shown. */
    public static List<String> validate(AgentOutput out, EvidenceLedger ledger) {
        List<String> v = new ArrayList<>();
        if (out == null) {
            return List.of("no output");
        }
        if (out.summary() == null || out.summary().strip().length() < MIN_SUMMARY) {
            v.add("summary missing or shorter than " + MIN_SUMMARY + " characters");
        } else if (out.summary().length() > MAX_SUMMARY) {
            v.add("summary longer than " + MAX_SUMMARY + " characters");
        }
        if (out.recommendation() == null) {
            v.add("recommendation missing or not one of APPROVE, REJECT, ESCALATE");
        }
        if (out.confidence() == null || out.confidence().isNaN() || out.confidence() < 0 || out.confidence() > 1) {
            v.add("confidence missing or outside [0, 1]");
        }
        if (out.evidenceIds() == null || out.evidenceIds().isEmpty()) {
            v.add("no evidence cited");
        } else {
            if (out.evidenceIds().size() > MAX_EVIDENCE) {
                v.add("more than " + MAX_EVIDENCE + " evidence ids");
            }
            if (new HashSet<>(out.evidenceIds()).size() != out.evidenceIds().size()) {
                v.add("duplicate evidence ids");
            }
            for (String id : out.evidenceIds()) {
                if (id == null || !ledger.contains(id)) {
                    v.add("cites evidence that does not exist: " + id);
                }
            }
        }
        return v;
    }
}
