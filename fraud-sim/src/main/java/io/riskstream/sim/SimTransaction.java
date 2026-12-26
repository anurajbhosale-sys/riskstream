package io.riskstream.sim;

import java.time.Instant;

/**
 * One synthetic transaction plus its ground-truth label. The label fields ({@code scenario}) are never sent
 * to the platform; they are only used for offline evaluation.
 */
public record SimTransaction(
        String accountId,
        long amountMinor,
        String currency,
        String merchantId,
        String merchantName,
        String merchantCategory,
        String country,
        String deviceId,
        double latitude,
        double longitude,
        String description,
        Instant occurredAt,
        Scenario scenario) {

    public boolean fraud() {
        return scenario.fraud();
    }

    public SimTransaction withOccurredAt(Instant t) {
        return new SimTransaction(accountId, amountMinor, currency, merchantId, merchantName, merchantCategory,
                country, deviceId, latitude, longitude, description, t, scenario);
    }
}
