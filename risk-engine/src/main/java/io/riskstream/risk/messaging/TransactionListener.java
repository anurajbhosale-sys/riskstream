package io.riskstream.risk.messaging;

import io.riskstream.contracts.Topics;
import io.riskstream.risk.decision.DecisionService;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * Consumes {@code transactions.v1}. Records are keyed by accountId, so one account's events land on one
 * partition and are processed in order by a single consumer thread.
 *
 * <p>Errors are handled by the container's error handler (see KafkaConfig): transient failures retry with
 * exponential backoff, then go to the dead-letter topic; poison messages go there immediately.
 */
@Component
public class TransactionListener {

    private final TransactionEventParser parser;
    private final DecisionService decisions;

    public TransactionListener(TransactionEventParser parser, DecisionService decisions) {
        this.parser = parser;
        this.decisions = decisions;
    }

    @KafkaListener(id = "transactions", topics = Topics.TRANSACTIONS)
    public void onTransaction(ConsumerRecord<String, String> record) {
        decisions.process(parser.parse(record.value()));
    }
}
