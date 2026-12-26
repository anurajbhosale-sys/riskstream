package io.riskstream.cases.agent;

import java.util.List;

/**
 * @param status          COMPLETED (validated agent output) or FALLBACK (rule-based summary; agent failed,
 *                        timed out, was circuit-broken, or produced invalid/ungrounded output)
 * @param fallbackReason  why the fallback was used
 * @param evidencePack    everything in the ledger, i.e. what the agent saw and could cite
 */
public record InvestigationResult(String provider, String model, String status, AgentOutput output,
                                  String fallbackReason, boolean injectionSuspected, long latencyMs,
                                  String rawOutput, List<EvidenceItem> evidencePack) {

    public static final String COMPLETED = "COMPLETED";
    public static final String FALLBACK = "FALLBACK";
}
