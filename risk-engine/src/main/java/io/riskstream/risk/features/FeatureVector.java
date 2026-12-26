package io.riskstream.risk.features;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Behavioural features for one transaction, computed from the account's prior events (never including the
 * transaction itself).
 *
 * @param available          false when the feature store was unreachable; all other values are then zero
 * @param priorCount         prior events in the 30-day window
 * @param velocity1h         prior events in the last hour
 * @param velocity24h        prior events in the last 24 hours
 * @param avgAmountMinor     mean prior amount in the 30-day window
 * @param amountZScore       (amount - mean) / max(stddev, floor); 0 when there is too little history
 * @param newDevice          device never seen on this account, and the account has history
 * @param deviceAgeHours     hours since this device was added to an account that already had history;
 *                           -1 when the device is new (see newDevice) or predates the account's history
 * @param distanceFromLastKm great-circle distance from the previous transaction
 * @param travelSpeedKmh     distance / time since the previous transaction
 */
public record FeatureVector(
        boolean available,
        int priorCount,
        int velocity1h,
        int velocity24h,
        double avgAmountMinor,
        double amountZScore,
        boolean newDevice,
        double deviceAgeHours,
        double distanceFromLastKm,
        double travelSpeedKmh) {

    private static final FeatureVector UNAVAILABLE = new FeatureVector(false, 0, 0, 0, 0, 0, false, -1, 0, 0);

    public static FeatureVector unavailable() {
        return UNAVAILABLE;
    }

    public Map<String, Double> asMap() {
        if (!available) {
            return Map.of();
        }
        Map<String, Double> m = new LinkedHashMap<>();
        m.put("priorCount", (double) priorCount);
        m.put("velocity1h", (double) velocity1h);
        m.put("velocity24h", (double) velocity24h);
        m.put("avgAmountMinor", round(avgAmountMinor));
        m.put("amountZScore", round(amountZScore));
        m.put("newDevice", newDevice ? 1.0 : 0.0);
        m.put("deviceAgeHours", round(deviceAgeHours));
        m.put("distanceFromLastKm", round(distanceFromLastKm));
        m.put("travelSpeedKmh", round(travelSpeedKmh));
        return m;
    }

    private static double round(double v) {
        return Math.round(v * 100) / 100.0;
    }
}
