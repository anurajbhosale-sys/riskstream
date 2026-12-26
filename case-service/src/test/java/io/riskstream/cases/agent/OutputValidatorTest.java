package io.riskstream.cases.agent;

import static org.assertj.core.api.Assertions.assertThat;

import io.riskstream.cases.support.Fixtures;
import java.util.List;
import org.junit.jupiter.api.Test;

class OutputValidatorTest {

    final CaseContext ctx = Fixtures.context(null, 1, 1);
    final EvidenceLedger ledger = new EvidenceLedger(ctx.evidence());
    final String txn = ctx.transactionEvidenceId();
    final String summary = "Large purchase from a new device far above the account's normal spend.";

    @Test
    void acceptsGroundedWellFormedOutput() {
        var out = new AgentOutput(summary, List.of(txn, "rule:NEW_DEVICE"), Recommendation.REJECT, 0.8);
        assertThat(OutputValidator.validate(out, ledger)).isEmpty();
    }

    @Test
    void rejectsEvidenceThatDoesNotExist() {
        var out = new AgentOutput(summary, List.of(txn, "txn:00000000", "case:fake"), Recommendation.APPROVE, 0.99);
        assertThat(OutputValidator.validate(out, ledger))
                .contains("cites evidence that does not exist: txn:00000000",
                        "cites evidence that does not exist: case:fake");
    }

    @Test
    void rejectsSchemaViolations() {
        assertThat(OutputValidator.validate(null, ledger)).isNotEmpty();
        assertThat(OutputValidator.validate(new AgentOutput("short", List.of(txn), Recommendation.REJECT, 0.5), ledger))
                .anyMatch(v -> v.startsWith("summary"));
        assertThat(OutputValidator.validate(new AgentOutput(summary, List.of(txn), null, 0.5), ledger))
                .anyMatch(v -> v.startsWith("recommendation"));
        assertThat(OutputValidator.validate(new AgentOutput(summary, List.of(txn), Recommendation.REJECT, 1.5), ledger))
                .anyMatch(v -> v.startsWith("confidence"));
        assertThat(OutputValidator.validate(new AgentOutput(summary, List.of(txn), Recommendation.REJECT, null), ledger))
                .anyMatch(v -> v.startsWith("confidence"));
        assertThat(OutputValidator.validate(new AgentOutput(summary, List.of(), Recommendation.REJECT, 0.5), ledger))
                .contains("no evidence cited");
        assertThat(OutputValidator.validate(new AgentOutput(summary, List.of(txn, txn), Recommendation.REJECT, 0.5), ledger))
                .contains("duplicate evidence ids");
        assertThat(OutputValidator.validate(new AgentOutput("x".repeat(2001), List.of(txn), Recommendation.REJECT, 0.5), ledger))
                .anyMatch(v -> v.contains("longer"));
    }
}
