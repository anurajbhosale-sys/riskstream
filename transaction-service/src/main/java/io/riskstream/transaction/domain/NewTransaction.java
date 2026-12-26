package io.riskstream.transaction.domain;

import java.time.Instant;

/** Validated input for a new transaction (framework-free). */
public record NewTransaction(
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
        Instant occurredAt) {
}
