package io.riskstream.risk.rules;

import io.riskstream.contracts.TransactionSubmitted;
import io.riskstream.risk.features.FeatureVector;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The rule vocabulary. Logic lives in code (reviewed, tested); thresholds and weights live in versioned rulesets
 * in Postgres so they can change without a deploy, and be shadow-tested first.
 */
public enum RuleType {

    /** Amount at or above a fixed threshold. Stateless. */
    HIGH_AMOUNT(false, List.of("minAmountMinor")) {
        @Override
        Optional<String> check(TransactionSubmitted tx, FeatureVector f, Params p) {
            long min = p.getLong("minAmountMinor");
            return tx.amountMinor() >= min
                    ? Optional.of("amount %d >= %d".formatted(tx.amountMinor(), min)) : Optional.empty();
        }
    },
    /** Merchant category in a high-risk list. Stateless. */
    MERCHANT_CATEGORY(false, List.of("categories")) {
        @Override
        Optional<String> check(TransactionSubmitted tx, FeatureVector f, Params p) {
            return p.getStrings("categories").contains(tx.merchantCategory())
                    ? Optional.of("merchant category " + tx.merchantCategory() + " is high risk") : Optional.empty();
        }
    },
    /** More than {@code max} prior transactions in the window ({@code 1h} or {@code 24h}). */
    VELOCITY(true, List.of("window", "max")) {
        @Override
        Optional<String> check(TransactionSubmitted tx, FeatureVector f, Params p) {
            String w = p.getString("window");
            int count = "24h".equals(w) ? f.velocity24h() : f.velocity1h();
            long max = p.getLong("max");
            return count > max ? Optional.of("%d prior transactions in %s > %d".formatted(count, w, max))
                    : Optional.empty();
        }

        @Override
        void validate(Params p) {
            super.validate(p);
            if (!List.of("1h", "24h").contains(p.getString("window"))) {
                throw new IllegalArgumentException("window must be 1h or 24h");
            }
        }
    },
    /** Many tiny charges in a short time: classic card testing. */
    SMALL_AMOUNT_BURST(true, List.of("maxAmountMinor", "minVelocity1h")) {
        @Override
        Optional<String> check(TransactionSubmitted tx, FeatureVector f, Params p) {
            long maxAmount = p.getLong("maxAmountMinor");
            long minVelocity = p.getLong("minVelocity1h");
            return tx.amountMinor() <= maxAmount && f.velocity1h() >= minVelocity
                    ? Optional.of("small amount %d with %d prior transactions in 1h"
                    .formatted(tx.amountMinor(), f.velocity1h())) : Optional.empty();
        }
    },
    /** Amount far above this account's normal spend. */
    AMOUNT_DEVIATION(true, List.of("minZScore")) {
        @Override
        Optional<String> check(TransactionSubmitted tx, FeatureVector f, Params p) {
            double min = p.getDouble("minZScore");
            return f.amountZScore() >= min
                    ? Optional.of("amount z-score %.1f >= %.1f (account mean %.0f)"
                    .formatted(f.amountZScore(), min, f.avgAmountMinor())) : Optional.empty();
        }
    },
    /** Device not seen on this account before, optionally only above an amount. */
    NEW_DEVICE(true, List.of("minAmountMinor")) {
        @Override
        Optional<String> check(TransactionSubmitted tx, FeatureVector f, Params p) {
            long min = p.getLong("minAmountMinor");
            return f.newDevice() && tx.amountMinor() >= min
                    ? Optional.of("device " + tx.deviceId() + " not seen on this account") : Optional.empty();
        }
    },
    /** Device first seen on this account recently (a fresh device, but not its first use). */
    RECENT_DEVICE(true, List.of("maxDeviceAgeHours")) {
        @Override
        Optional<String> check(TransactionSubmitted tx, FeatureVector f, Params p) {
            double maxAge = p.getDouble("maxDeviceAgeHours");
            return f.deviceAgeHours() >= 0 && f.deviceAgeHours() < maxAge
                    ? Optional.of("device first seen %.1f h ago".formatted(f.deviceAgeHours())) : Optional.empty();
        }
    },
    /** Implied travel speed from the previous transaction is not physically plausible. */
    IMPOSSIBLE_TRAVEL(true, List.of("maxSpeedKmh", "minDistanceKm")) {
        @Override
        Optional<String> check(TransactionSubmitted tx, FeatureVector f, Params p) {
            double maxSpeed = p.getDouble("maxSpeedKmh");
            double minKm = p.getDouble("minDistanceKm");
            return f.distanceFromLastKm() >= minKm && f.travelSpeedKmh() > maxSpeed
                    ? Optional.of("%.0f km from previous transaction at %.0f km/h"
                    .formatted(f.distanceFromLastKm(), f.travelSpeedKmh())) : Optional.empty();
        }
    };

    private final boolean requiresFeatures;
    private final List<String> requiredParams;

    RuleType(boolean requiresFeatures, List<String> requiredParams) {
        this.requiresFeatures = requiresFeatures;
        this.requiredParams = requiredParams;
    }

    public boolean requiresFeatures() {
        return requiresFeatures;
    }

    abstract Optional<String> check(TransactionSubmitted tx, FeatureVector f, Params p);

    void validate(Params p) {
        for (String name : requiredParams) {
            if (!p.has(name)) {
                throw new IllegalArgumentException(name() + " requires parameter '" + name + "'");
            }
        }
        // Dry-run against a probe so a wrongly-typed parameter is rejected at creation time, not on every
        // live transaction (where it would fail, retry and dead-letter the whole stream).
        try {
            check(PROBE_TX, PROBE_FEATURES, p);
        } catch (ClassCastException | NullPointerException e) {
            throw new IllegalArgumentException(name() + " has a parameter of the wrong type: " + e.getMessage());
        }
    }

    private static final TransactionSubmitted PROBE_TX = new TransactionSubmitted(1, new java.util.UUID(0, 0),
            new java.util.UUID(0, 1), "probe", 1, "USD", "m", "m", "0000", "US", "d", 0, 0, "",
            java.time.Instant.EPOCH, java.time.Instant.EPOCH);
    private static final FeatureVector PROBE_FEATURES = new FeatureVector(true, 1, 1, 1, 1, 1, true, 1, 1, 1);

    /** Typed view over a rule's JSON parameters. */
    record Params(Map<String, Object> raw) {
        boolean has(String k) {
            return raw.containsKey(k) && raw.get(k) != null;
        }

        long getLong(String k) {
            return ((Number) raw.get(k)).longValue();
        }

        double getDouble(String k) {
            return ((Number) raw.get(k)).doubleValue();
        }

        String getString(String k) {
            return String.valueOf(raw.get(k));
        }

        @SuppressWarnings("unchecked")
        List<String> getStrings(String k) {
            return ((List<Object>) raw.get(k)).stream().map(String::valueOf).toList();
        }
    }
}
