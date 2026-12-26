package io.riskstream.contracts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class ContractSerializationTest {

    private final JsonMapper mapper = JsonMapper.builder().build();

    static TransactionSubmitted sample() {
        return new TransactionSubmitted(1, UUID.randomUUID(), UUID.randomUUID(), "acc-1", 1999, "USD",
                "m-1", "Corner Shop", "5411", "US", "dev-1", 40.7, -74.0, "groceries",
                Instant.parse("2026-01-01T10:00:00Z"), Instant.parse("2026-01-01T10:00:01Z"));
    }

    @Test
    void transactionSubmittedRoundTrips() {
        TransactionSubmitted tx = sample();
        String json = mapper.writeValueAsString(tx);
        assertThat(mapper.readValue(json, TransactionSubmitted.class)).isEqualTo(tx);
    }

    @Test
    void decisionRoundTrips() {
        TransactionSubmitted tx = sample();
        RiskDecisionMade d = new RiskDecisionMade(1, UUID.randomUUID(), tx.transactionId(), tx.accountId(),
                Outcome.REVIEW, 55, List.of("NEW_DEVICE"),
                List.of(new TriggeredRule("NEW_DEVICE", 55, "device dev-1 not seen before")), 3, Map.of("velocity1h", 2.0), false, tx,
                Instant.parse("2026-01-01T10:00:02Z"));
        String json = mapper.writeValueAsString(d);
        assertThat(mapper.readValue(json, RiskDecisionMade.class)).isEqualTo(d);
    }

    @Test
    void rejectsNonPositiveAmount() {
        assertThatThrownBy(() -> new TransactionSubmitted(1, UUID.randomUUID(), UUID.randomUUID(), "a", 0, "USD",
                "m", "n", "5411", "US", "d", 0, 0, "", Instant.now(), Instant.now()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void outcomeSeverityOrdering() {
        assertThat(Outcome.APPROVE.atLeast(Outcome.REVIEW)).isEqualTo(Outcome.REVIEW);
        assertThat(Outcome.DECLINE.atLeast(Outcome.REVIEW)).isEqualTo(Outcome.DECLINE);
        assertThat(Outcome.APPROVE.needsCase()).isFalse();
        assertThat(Outcome.REVIEW.needsCase()).isTrue();
    }
}
