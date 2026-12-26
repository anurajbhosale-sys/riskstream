package io.riskstream.risk.features;

import io.riskstream.contracts.TransactionSubmitted;
import java.util.UUID;

/**
 * Compact per-account history entry. Encoded deterministically from the event so that writing it twice
 * (a redelivery) is a no-op in a Redis sorted set.
 */
public record HistoryEvent(UUID transactionId, long occurredAtMillis, long amountMinor, double latitude,
                           double longitude) {

    public static HistoryEvent of(TransactionSubmitted tx) {
        return new HistoryEvent(tx.transactionId(), tx.occurredAt().toEpochMilli(), tx.amountMinor(),
                tx.latitude(), tx.longitude());
    }

    public String encode() {
        return transactionId + "|" + amountMinor + "|" + latitude + "|" + longitude;
    }

    public static HistoryEvent decode(String member, double score) {
        String[] p = member.split("\\|");
        return new HistoryEvent(UUID.fromString(p[0]), (long) score, Long.parseLong(p[1]),
                Double.parseDouble(p[2]), Double.parseDouble(p[3]));
    }
}
