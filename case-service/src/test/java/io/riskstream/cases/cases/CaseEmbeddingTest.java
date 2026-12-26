package io.riskstream.cases.cases;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import io.riskstream.cases.support.Fixtures;
import io.riskstream.contracts.Outcome;
import io.riskstream.contracts.RiskDecisionMade;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CaseEmbeddingTest {

    static double cosine(float[] a, float[] b) {
        double d = 0;
        for (int i = 0; i < a.length; i++) {
            d += a[i] * b[i];
        }
        return d;
    }

    static RiskDecisionMade withReasons(List<String> reasons, Map<String, Double> features) {
        var base = Fixtures.decision(Fixtures.tx("acc", 150_000, ""), Outcome.REVIEW);
        return new RiskDecisionMade(1, base.eventId(), base.transactionId(), base.accountId(), base.outcome(), 60,
                reasons, List.of(), 1, features, false, base.transaction(), base.decidedAt());
    }

    @Test
    void isUnitLengthAndDeterministic() {
        var d = Fixtures.decision(Fixtures.tx("acc", 150_000, ""), Outcome.REVIEW);
        float[] v = CaseEmbedding.of(d);
        assertThat(v).hasSize(CaseEmbedding.DIMENSIONS);
        assertThat(cosine(v, v)).isCloseTo(1.0, within(1e-5));
        assertThat(CaseEmbedding.of(d)).isEqualTo(v);
    }

    @Test
    void casesWithTheSameRiskProfileAreCloserThanDifferentOnes() {
        var takeoverA = withReasons(List.of("AMOUNT_DEVIATION", "NEW_DEVICE"), Map.of("amountZScore", 9.0, "newDevice", 1.0));
        var takeoverB = withReasons(List.of("AMOUNT_DEVIATION", "NEW_DEVICE"), Map.of("amountZScore", 11.0, "newDevice", 1.0));
        var travel = withReasons(List.of("IMPOSSIBLE_TRAVEL"), Map.of("travelSpeedKmh", 9000.0));
        assertThat(cosine(CaseEmbedding.of(takeoverA), CaseEmbedding.of(takeoverB)))
                .isGreaterThan(cosine(CaseEmbedding.of(takeoverA), CaseEmbedding.of(travel)));
    }

    @Test
    void rendersPgVectorLiteral() {
        assertThat(CaseEmbedding.toPgVector(new float[] {0.5f, 0.25f})).isEqualTo("[0.500000,0.250000]");
    }
}
