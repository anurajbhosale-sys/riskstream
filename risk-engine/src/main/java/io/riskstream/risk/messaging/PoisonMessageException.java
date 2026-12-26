package io.riskstream.risk.messaging;

/** The record can never be processed (unparseable, unsupported version, contract violation). Not retried. */
public class PoisonMessageException extends RuntimeException {
    public PoisonMessageException(String message, Throwable cause) {
        super(message, cause);
    }
}
