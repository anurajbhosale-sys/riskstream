package io.riskstream.risk.features;

import io.riskstream.contracts.TransactionSubmitted;

public interface FeatureStore {

    /**
     * Computes features from the account's prior history, then records this transaction into that history.
     * Must be idempotent: calling it twice for the same transaction yields the same features and history.
     * Must not throw when the backing store is down; return {@link FeatureVector#unavailable()} instead.
     */
    FeatureVector computeAndRecord(TransactionSubmitted tx);
}
