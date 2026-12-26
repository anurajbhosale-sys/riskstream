package io.riskstream.transaction.domain;

/** Outcome of an idempotent submission. */
public sealed interface SubmissionResult {

    Transaction transaction();

    /** First time this idempotency key was seen: the transaction and its outbox event were written. */
    record Created(Transaction transaction) implements SubmissionResult {
    }

    /** Same key and same payload as an earlier request: the original transaction is returned, nothing written. */
    record Replayed(Transaction transaction) implements SubmissionResult {
    }
}
