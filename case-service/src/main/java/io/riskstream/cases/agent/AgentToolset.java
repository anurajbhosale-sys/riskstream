package io.riskstream.cases.agent;

import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

/**
 * Tools exposed to an LLM for one investigation. They are bound to this case: the model cannot pass an account
 * or case id, so it cannot read anything else. Everything returned is recorded in the evidence ledger, so it
 * becomes citable.
 */
public class AgentToolset {

    private final InvestigationTools tools;
    private final EvidenceLedger ledger;
    private final UUID caseId;
    private final UUID transactionId;
    private final String accountId;

    public AgentToolset(InvestigationTools tools, EvidenceLedger ledger, UUID caseId, UUID transactionId,
                        String accountId) {
        this.tools = tools;
        this.ledger = ledger;
        this.caseId = caseId;
        this.transactionId = transactionId;
        this.accountId = accountId;
    }

    @Tool(description = "Returns earlier transactions on this case's account, newest first, as evidence items.")
    public String transactionHistory(@ToolParam(description = "How many transactions, 1-50") int limit) {
        return render(tools.transactionHistory(accountId, transactionId, limit));
    }

    @Tool(description = "Returns the most similar past cases with the analyst's final decision, as evidence items.")
    public String similarCases(@ToolParam(description = "How many cases, 1-20") int k) {
        return render(tools.similarCases(caseId, k));
    }

    private String render(List<EvidenceItem> items) {
        ledger.record(items);
        return items.isEmpty() ? "(none)" : items.stream().map(PromptBuilder::render).collect(Collectors.joining("\n"));
    }
}
