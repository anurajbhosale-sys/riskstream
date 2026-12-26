package io.riskstream.risk.messaging;

import io.riskstream.contracts.TransactionSubmitted;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

@Component
public class TransactionEventParser {

    private final JsonMapper json;

    public TransactionEventParser(JsonMapper json) {
        this.json = json;
    }

    public TransactionSubmitted parse(String payload) {
        if (payload == null || payload.isBlank()) {
            throw new PoisonMessageException("empty payload", null);
        }
        TransactionSubmitted event;
        try {
            event = json.readValue(payload, TransactionSubmitted.class);
        } catch (JacksonException e) {
            Throwable root = e;
            while (root.getCause() != null) {
                root = root.getCause();
            }
            if (root instanceof IllegalArgumentException || root instanceof NullPointerException) {
                throw new PoisonMessageException("contract violation: " + root.getMessage(), e);
            }
            throw new PoisonMessageException("unparseable TransactionSubmitted: " + e.getOriginalMessage(), e);
        }
        if (event.schemaVersion() != TransactionSubmitted.CURRENT_SCHEMA_VERSION) {
            throw new PoisonMessageException("unsupported schemaVersion " + event.schemaVersion(), null);
        }
        return event;
    }
}
