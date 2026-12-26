package io.riskstream.transaction.domain;

/** The idempotency key was already used with a different request payload. */
public class IdempotencyConflictException extends RuntimeException {
    public IdempotencyConflictException(String key) {
        super("Idempotency-Key '" + key + "' was already used with a different request body");
    }
}
