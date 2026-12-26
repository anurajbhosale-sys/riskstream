package io.riskstream.cases.agent;

import java.util.List;
import java.util.UUID;

/**
 * Everything gathered for one investigation before the agent runs.
 *
 * @param caseFacts trusted, structured facts about the case (no free text)
 */
public record CaseContext(UUID caseId, UUID transactionId, String accountId, String outcome, int score,
                          java.util.Map<String, Object> caseFacts, List<EvidenceItem> evidence) {

    public String transactionEvidenceId() {
        return "txn:" + transactionId;
    }
}
