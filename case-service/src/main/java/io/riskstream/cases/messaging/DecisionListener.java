package io.riskstream.cases.messaging;

import io.riskstream.cases.cases.CaseService;
import io.riskstream.contracts.RiskDecisionMade;
import io.riskstream.contracts.Topics;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** Consumes every decision: records it in the account read model and opens a case for REVIEW / DECLINE. */
@Component
public class DecisionListener {

    private final JsonMapper json;
    private final CaseService cases;

    public DecisionListener(JsonMapper json, CaseService cases) {
        this.json = json;
        this.cases = cases;
    }

    @KafkaListener(id = "decisions", topics = Topics.DECISIONS)
    public void onDecision(ConsumerRecord<String, String> record) {
        RiskDecisionMade d = json.readValue(record.value(), RiskDecisionMade.class);
        if (d.schemaVersion() != RiskDecisionMade.CURRENT_SCHEMA_VERSION) {
            throw new IllegalArgumentException("unsupported schemaVersion " + d.schemaVersion());
        }
        cases.onDecision(d);
    }
}
