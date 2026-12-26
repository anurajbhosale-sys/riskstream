package io.riskstream.risk.features;

import io.riskstream.contracts.TransactionSubmitted;
import java.time.Duration;
import java.util.Collection;

/**
 * Pure feature computation shared by the Redis store and the in-memory store used for offline evaluation,
 * so both produce identical features for identical history.
 */
public final class FeatureCalculator {

    public static final Duration WINDOW = Duration.ofDays(30);
    static final int MIN_HISTORY_FOR_ZSCORE = 5;
    private static final double EARTH_RADIUS_KM = 6371.0;

    private FeatureCalculator() {
    }

    /**
     * @param history           the account's recorded events (may include this transaction and later ones;
     *                          both are ignored)
     * @param deviceFirstSeenMillis when an earlier transaction first used this device on the account, or null
     */
    public static FeatureVector compute(TransactionSubmitted tx, Collection<HistoryEvent> history,
                                        Long deviceFirstSeenMillis) {
        long t = tx.occurredAt().toEpochMilli();
        long windowStart = t - WINDOW.toMillis();
        int prior = 0;
        int v1h = 0;
        int v24h = 0;
        double sum = 0;
        double sumSq = 0;
        HistoryEvent last = null;
        long earliest = Long.MAX_VALUE;
        for (HistoryEvent e : history) {
            if (e.transactionId().equals(tx.transactionId()) || e.occurredAtMillis() > t
                    || e.occurredAtMillis() < windowStart) {
                continue;
            }
            prior++;
            long age = t - e.occurredAtMillis();
            if (age <= Duration.ofHours(1).toMillis()) {
                v1h++;
            }
            if (age <= Duration.ofHours(24).toMillis()) {
                v24h++;
            }
            sum += e.amountMinor();
            sumSq += (double) e.amountMinor() * e.amountMinor();
            earliest = Math.min(earliest, e.occurredAtMillis());
            if (last == null || e.occurredAtMillis() > last.occurredAtMillis()) {
                last = e;
            }
        }
        double mean = prior == 0 ? 0 : sum / prior;
        double variance = prior == 0 ? 0 : Math.max(0, sumSq / prior - mean * mean);
        double z = 0;
        if (prior >= MIN_HISTORY_FOR_ZSCORE) {
            // Floor the deviation so a very regular account doesn't turn small changes into huge z-scores.
            double sd = Math.max(Math.sqrt(variance), Math.max(0.25 * mean, 500));
            z = (tx.amountMinor() - mean) / sd;
        }
        double km = 0;
        double speed = 0;
        if (last != null) {
            km = distanceKm(last.latitude(), last.longitude(), tx.latitude(), tx.longitude());
            double hours = Math.max(t - last.occurredAtMillis(), 60_000) / 3_600_000.0;
            speed = km / hours;
        }
        boolean newDevice = prior > 0 && deviceFirstSeenMillis == null;
        double deviceAgeHours = -1;
        if (deviceFirstSeenMillis != null && deviceFirstSeenMillis > earliest) {
            deviceAgeHours = Math.max(0, t - deviceFirstSeenMillis) / 3_600_000.0;
        }
        return new FeatureVector(true, prior, v1h, v24h, mean, z, newDevice, deviceAgeHours, km, speed);
    }

    public static double distanceKm(double lat1, double lon1, double lat2, double lon2) {
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2) + Math.cos(Math.toRadians(lat1))
                * Math.cos(Math.toRadians(lat2)) * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return 2 * EARTH_RADIUS_KM * Math.asin(Math.min(1.0, Math.sqrt(a)));
    }
}
