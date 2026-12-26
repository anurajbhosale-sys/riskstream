package io.riskstream.cases.cases;

import io.riskstream.contracts.RiskDecisionMade;
import java.util.Locale;
import java.util.Map;

/**
 * Deterministic 32-dimension embedding of a case's risk profile, used for pgvector similarity search.
 *
 * <p>Similar fraud cases share triggered rules, feature ranges and merchant types far more than wording, so a
 * structured vector works better here than a text embedding, needs no API call, and makes the eval reproducible.
 * Layout: [0-15] hashed reason codes, [16] log amount, [17] velocity, [18] amount z-score, [19] new device,
 * [20] travel speed, [21] recent device, [22-29] hashed merchant category, [30] declined, [31] degraded.
 */
public final class CaseEmbedding {

    public static final int DIMENSIONS = 32;

    private CaseEmbedding() {
    }

    public static float[] of(RiskDecisionMade d) {
        float[] v = new float[DIMENSIONS];
        for (String code : d.reasonCodes()) {
            v[Math.floorMod(code.hashCode(), 16)] += 1.0f;
        }
        Map<String, Double> f = d.features();
        v[16] = (float) (Math.log10(Math.max(1, d.transaction().amountMinor())) / 7.0);
        v[17] = (float) (Math.min(f.getOrDefault("velocity1h", 0.0), 20) / 20.0);
        v[18] = (float) (Math.clamp(f.getOrDefault("amountZScore", 0.0), 0, 20) / 20.0);
        v[19] = f.getOrDefault("newDevice", 0.0).floatValue();
        v[20] = (float) (Math.min(f.getOrDefault("travelSpeedKmh", 0.0), 20_000) / 20_000.0);
        double age = f.getOrDefault("deviceAgeHours", -1.0);
        v[21] = age >= 0 && age < 24 ? 1f : 0f;
        v[22 + Math.floorMod(d.transaction().merchantCategory().hashCode(), 8)] = 0.5f;
        v[30] = "DECLINE".equals(d.outcome().name()) ? 0.5f : 0f;
        v[31] = d.degraded() ? 0.5f : 0f;
        double norm = 0;
        for (float x : v) {
            norm += x * x;
        }
        norm = Math.sqrt(norm);
        if (norm > 0) {
            for (int i = 0; i < v.length; i++) {
                v[i] = (float) (v[i] / norm);
            }
        }
        return v;
    }

    public static String toPgVector(float[] v) {
        StringBuilder b = new StringBuilder("[");
        for (int i = 0; i < v.length; i++) {
            if (i > 0) {
                b.append(',');
            }
            b.append(String.format(Locale.ROOT, "%.6f", v[i]));
        }
        return b.append(']').toString();
    }
}
