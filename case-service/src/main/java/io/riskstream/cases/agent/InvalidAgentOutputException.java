package io.riskstream.cases.agent;

/** The model replied, but not with a usable AgentOutput. */
public class InvalidAgentOutputException extends RuntimeException {
    private final String raw;

    public InvalidAgentOutputException(String message, String raw) {
        super(message);
        this.raw = raw;
    }

    public String raw() {
        return raw;
    }
}
