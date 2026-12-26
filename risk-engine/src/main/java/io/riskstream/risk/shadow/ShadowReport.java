package io.riskstream.risk.shadow;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Live vs shadow comparison for one candidate ruleset.
 *
 * @param matrix     live outcome -> shadow outcome -> count
 * @param escalated  shadow stricter than live (e.g. APPROVE -> REVIEW)
 * @param relaxed    shadow more lenient than live
 * @param reasonCounts how often each reason code fired, live vs shadow, over the compared transactions
 */
public record ShadowReport(int candidateVersion, int liveVersion, long compared, long agreed, double agreementRate,
                           long escalated, long relaxed, Map<String, Map<String, Long>> matrix,
                           Map<String, long[]> reasonCounts, List<Difference> recentDifferences) {

    public record Difference(UUID transactionId, String accountId, long amountMinor, String liveOutcome,
                             int liveScore, String shadowOutcome, int shadowScore, List<String> liveReasons,
                             List<String> shadowReasons, java.time.Instant decidedAt) {
    }
}
