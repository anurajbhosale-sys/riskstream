package io.riskstream.risk.features;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import io.riskstream.contracts.TransactionSubmitted;
import io.riskstream.risk.support.Events;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class FeatureCalculatorTest {

    final Instant t0 = Instant.parse("2026-02-01T12:00:00Z");

    List<HistoryEvent> history(long... minutesAgoAndAmounts) {
        List<HistoryEvent> h = new ArrayList<>();
        for (int i = 0; i < minutesAgoAndAmounts.length; i += 2) {
            TransactionSubmitted e = Events.tx().at(t0.minus(Duration.ofMinutes(minutesAgoAndAmounts[i])))
                    .amount(minutesAgoAndAmounts[i + 1]).build();
            h.add(HistoryEvent.of(e));
        }
        return h;
    }

    @Test
    void emptyHistoryGivesNeutralFeatures() {
        FeatureVector f = FeatureCalculator.compute(Events.tx().at(t0).build(), List.of(), null);
        assertThat(f.available()).isTrue();
        assertThat(f.priorCount()).isZero();
        assertThat(f.newDevice()).as("an account's very first device is not 'new'").isFalse();
        assertThat(f.amountZScore()).isZero();
        assertThat(f.travelSpeedKmh()).isZero();
    }

    @Test
    void countsVelocityInSlidingWindows() {
        var h = history(5, 1000, 30, 1000, 59, 1000, 61, 1000, 60 * 23, 1000, 60 * 25, 1000);
        FeatureVector f = FeatureCalculator.compute(Events.tx().at(t0).build(), h, 0L);
        assertThat(f.velocity1h()).isEqualTo(3);
        assertThat(f.velocity24h()).isEqualTo(5);
        assertThat(f.priorCount()).isEqualTo(6);
    }

    @Test
    void ignoresItselfAndLaterEvents() {
        TransactionSubmitted tx = Events.tx().at(t0).build();
        List<HistoryEvent> h = new ArrayList<>(history(10, 1000));
        h.add(HistoryEvent.of(tx));
        h.add(HistoryEvent.of(Events.tx().at(t0.plusSeconds(60)).build()));
        FeatureVector f = FeatureCalculator.compute(tx, h, 0L);
        assertThat(f.priorCount()).isEqualTo(1);
    }

    @Test
    void ignoresEventsOutsideThirtyDayWindow() {
        var h = history(60L * 24 * 31, 1000, 60, 1000);
        assertThat(FeatureCalculator.compute(Events.tx().at(t0).build(), h, 0L).priorCount()).isEqualTo(1);
    }

    @Test
    void amountZScoreNeedsEnoughHistoryAndUsesFlooredDeviation() {
        var few = history(100, 2000, 200, 2000);
        assertThat(FeatureCalculator.compute(Events.tx().at(t0).amount(90_000).build(), few, 0L).amountZScore())
                .isZero();
        var many = history(100, 2000, 200, 2000, 300, 2000, 400, 2000, 500, 2000, 600, 2000);
        FeatureVector f = FeatureCalculator.compute(Events.tx().at(t0).amount(12_000).build(), many, 0L);
        // stddev is 0, floored at max(25% of mean = 500, 500) = 500 -> z = (12000 - 2000) / 500
        assertThat(f.amountZScore()).isCloseTo(20.0, within(1e-9));
        assertThat(f.avgAmountMinor()).isEqualTo(2000.0);
    }

    @Test
    void newDeviceOnlyWhenAccountHasHistory() {
        var h = history(60, 1000);
        assertThat(FeatureCalculator.compute(Events.tx().at(t0).build(), h, null).newDevice()).isTrue();
        assertThat(FeatureCalculator.compute(Events.tx().at(t0).build(), h, t0.minusSeconds(7200).toEpochMilli())
                .newDevice()).isFalse();
    }

    @Test
    void deviceAgeOnlyForDevicesAddedAfterHistoryStarted() {
        var h = history(60 * 48, 1000, 60, 1000);
        long addedTwoHoursAgo = t0.minus(Duration.ofHours(2)).toEpochMilli();
        assertThat(FeatureCalculator.compute(Events.tx().at(t0).build(), h, addedTwoHoursAgo).deviceAgeHours())
                .isCloseTo(2.0, within(1e-9));
        long original = t0.minus(Duration.ofHours(48)).toEpochMilli();
        assertThat(FeatureCalculator.compute(Events.tx().at(t0).build(), h, original).deviceAgeHours())
                .as("the account's original device").isEqualTo(-1);
    }

    @Test
    void computesTravelSpeedFromPreviousTransaction() {
        // New York -> London (~5570 km) in 30 minutes
        List<HistoryEvent> h = List.of(HistoryEvent.of(Events.tx().at(t0.minus(Duration.ofMinutes(30)))
                .location(40.71, -74.0).build()));
        FeatureVector f = FeatureCalculator.compute(Events.tx().at(t0).location(51.51, -0.13).build(), h, 0L);
        assertThat(f.distanceFromLastKm()).isBetween(5500.0, 5650.0);
        assertThat(f.travelSpeedKmh()).isBetween(11_000.0, 11_300.0);
    }

    @Test
    void historyEncodingRoundTrips() {
        HistoryEvent e = HistoryEvent.of(Events.tx().at(t0).amount(4321).location(-33.87, 151.21).build());
        assertThat(HistoryEvent.decode(e.encode(), e.occurredAtMillis())).isEqualTo(e);
    }
}
