package io.riskstream.contracts;

/** Kafka topic names. The version suffix changes only on a breaking schema change. */
public final class Topics {
    /** Accepted transactions, keyed by accountId so all events for one account stay ordered. */
    public static final String TRANSACTIONS = "transactions.v1";
    /** Records that could not be processed after retries (or are unparseable). */
    public static final String TRANSACTIONS_DLT = "transactions.v1.dlt";
    /** Risk decisions, keyed by accountId. */
    public static final String DECISIONS = "decisions.v1";

    /** Header carrying the event type name, e.g. {@code TransactionSubmitted}. */
    public static final String HEADER_EVENT_TYPE = "event-type";
    /** Header carrying the payload schema version. */
    public static final String HEADER_SCHEMA_VERSION = "schema-version";

    private Topics() {
    }
}
