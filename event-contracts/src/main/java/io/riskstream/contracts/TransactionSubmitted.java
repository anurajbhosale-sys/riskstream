package io.riskstream.contracts;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Emitted by transaction-service (through its outbox) once a transaction has been durably accepted.
 *
 * <p>{@code description} and {@code merchantName} are free text supplied by the caller. Every consumer must
 * treat them as untrusted input (they are fed to an LLM in case-service).
 *
 * @param schemaVersion  payload version, currently 1
 * @param eventId        unique id of this event (equals the outbox row id)
 * @param transactionId  id assigned by transaction-service
 * @param accountId      partition key
 * @param amountMinor    amount in minor units (cents); always positive
 * @param currency       ISO-4217 code
 * @param merchantCategory ISO-18245 merchant category code (MCC), four digits
 * @param country        ISO-3166 alpha-2 country where the transaction happened
 * @param latitude       approximate location of the transaction
 * @param longitude      approximate location of the transaction
 * @param occurredAt     when the payment happened (client clock), used for feature windows
 * @param receivedAt     when transaction-service accepted it, used for end-to-end latency
 */
public record TransactionSubmitted(
        int schemaVersion,
        UUID eventId,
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

    public static final int CURRENT_SCHEMA_VERSION = 1;
    public static final String EVENT_TYPE = "TransactionSubmitted";

    public TransactionSubmitted {
        Objects.requireNonNull(eventId, "eventId");
        Objects.requireNonNull(transactionId, "transactionId");
        Objects.requireNonNull(accountId, "accountId");
        Objects.requireNonNull(currency, "currency");
        Objects.requireNonNull(occurredAt, "occurredAt");
        Objects.requireNonNull(receivedAt, "receivedAt");
        if (amountMinor <= 0) {
            throw new IllegalArgumentException("amountMinor must be positive");
        }
    }
}
