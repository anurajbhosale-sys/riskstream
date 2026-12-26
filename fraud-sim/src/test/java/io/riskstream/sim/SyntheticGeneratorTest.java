package io.riskstream.sim;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class SyntheticGeneratorTest {

    @Test
    void sameSeedProducesIdenticalOutput() {
        var cfg = SyntheticGenerator.Config.of(42, 50, 5);
        assertThat(SyntheticGenerator.generate(cfg)).isEqualTo(SyntheticGenerator.generate(cfg));
    }

    @Test
    void differentSeedsProduceDifferentAccounts() {
        var a = SyntheticGenerator.generate(SyntheticGenerator.Config.of(1, 10, 2));
        var b = SyntheticGenerator.generate(SyntheticGenerator.Config.of(2, 10, 2));
        assertThat(a.getFirst().accountId()).isNotEqualTo(b.getFirst().accountId());
    }

    @Test
    void containsEveryFraudScenarioAndIsSortedByTime() {
        List<SimTransaction> txs = SyntheticGenerator.generate(SyntheticGenerator.Config.of(42, 400, 14));
        Map<Scenario, Long> counts = txs.stream()
                .collect(Collectors.groupingBy(SimTransaction::scenario, Collectors.counting()));
        assertThat(counts).containsKeys(Scenario.FRAUD_CARD_TESTING, Scenario.FRAUD_ACCOUNT_TAKEOVER,
                Scenario.FRAUD_IMPOSSIBLE_TRAVEL, Scenario.FRAUD_AMOUNT_ANOMALY, Scenario.LEGIT_TRAVEL);
        for (int i = 1; i < txs.size(); i++) {
            assertThat(txs.get(i).occurredAt()).isAfterOrEqualTo(txs.get(i - 1).occurredAt());
        }
        double fraudShare = txs.stream().filter(SimTransaction::fraud).count() / (double) txs.size();
        assertThat(fraudShare).isBetween(0.002, 0.05);
    }

    @Test
    void legitTravelIsPhysicallyPossible() {
        List<SimTransaction> txs = SyntheticGenerator.generate(SyntheticGenerator.Config.of(42, 400, 14));
        Map<String, List<SimTransaction>> byAccount = txs.stream().filter(t -> !t.fraud())
                .collect(Collectors.groupingBy(SimTransaction::accountId));
        byAccount.values().forEach(list -> {
            for (int i = 1; i < list.size(); i++) {
                var p = list.get(i - 1);
                var c = list.get(i);
                double km = Geo.distanceKm(p.latitude(), p.longitude(), c.latitude(), c.longitude());
                double hours = Math.max(1e-9, (c.occurredAt().getEpochSecond() - p.occurredAt().getEpochSecond()) / 3600.0);
                if (km > 500) {
                    assertThat(km / hours).as("legit travel speed for %s", c.accountId()).isLessThan(900);
                }
            }
        });
    }

    @Test
    void containsNoRealLookingCardNumbers() {
        SyntheticGenerator.generate(SyntheticGenerator.Config.of(42, 100, 3)).forEach(t ->
                assertThat(t.description() + t.accountId() + t.deviceId()).doesNotContainPattern("\\d{13,19}"));
    }
}
