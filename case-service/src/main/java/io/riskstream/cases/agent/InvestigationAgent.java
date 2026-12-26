package io.riskstream.cases.agent;

/** An investigator. Implementations must not have side effects beyond reading evidence. */
public interface InvestigationAgent {

    /** Provider label stored with each investigation, e.g. {@code stub}, {@code anthropic}. */
    String provider();

    String model();

    /**
     * @param ledger the evidence already gathered; tools the agent calls add what they read to it
     */
    AgentOutput investigate(CaseContext context, EvidenceLedger ledger) throws Exception;
}
