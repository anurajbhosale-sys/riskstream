package io.riskstream.transaction.domain;

import java.time.Instant;
import java.util.UUID;

public record Transaction(
        UUID id,
        String clientId,
        String idempotencyKey,
        String requestHash,
        NewTransaction details,
        Instant receivedAt) {
}
