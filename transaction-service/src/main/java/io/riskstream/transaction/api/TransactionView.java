package io.riskstream.transaction.api;

import io.riskstream.transaction.domain.NewTransaction;
import io.riskstream.transaction.domain.Transaction;
import java.time.Instant;
import java.util.UUID;

public record TransactionView(
        UUID transactionId,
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
        Instant receivedAt) {

    static TransactionView of(Transaction t) {
        NewTransaction d = t.details();
        return new TransactionView(t.id(), d.accountId(), d.amountMinor(), d.currency(), d.merchantId(),
                d.merchantName(), d.merchantCategory(), d.country(), d.deviceId(), d.latitude(), d.longitude(),
                d.description(), d.occurredAt(), t.receivedAt());
    }
}
