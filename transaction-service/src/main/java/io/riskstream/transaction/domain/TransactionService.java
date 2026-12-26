package io.riskstream.transaction.domain;

import io.micrometer.core.instrument.MeterRegistry;
import io.riskstream.contracts.Topics;
import io.riskstream.contracts.TransactionSubmitted;
import io.riskstream.transaction.outbox.OutboxWriter;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TransactionService {

    static final Duration MAX_CLOCK_SKEW = Duration.ofMinutes(5);

    private final TransactionRepository repository;
    private final OutboxWriter outbox;
    private final Clock clock;
    private final MeterRegistry meters;

    public TransactionService(TransactionRepository repository, OutboxWriter outbox, Clock clock, MeterRegistry meters) {
        this.repository = repository;
        this.outbox = outbox;
        this.clock = clock;
        this.meters = meters;
    }

    /**
     * Accepts a transaction exactly once per (client, idempotency key). The transaction row and its outbox event
     * are written in one database transaction.
     */
    @Transactional
    public SubmissionResult submit(String clientId, String idempotencyKey, NewTransaction details) {
        Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
        if (details.occurredAt().isAfter(now.plus(MAX_CLOCK_SKEW))) {
            throw new InvalidTransactionException("occurredAt is in the future");
        }
        String hash = RequestHasher.hash(details);
        Transaction candidate = new Transaction(UUID.randomUUID(), clientId, idempotencyKey, hash, details, now);

        if (repository.insertIfAbsent(candidate)) {
            UUID eventId = UUID.randomUUID();
            TransactionSubmitted event = toEvent(eventId, candidate);
            outbox.append(eventId, candidate.id(), Topics.TRANSACTIONS, details.accountId(),
                    TransactionSubmitted.EVENT_TYPE, TransactionSubmitted.CURRENT_SCHEMA_VERSION, event);
            meters.counter("riskstream.transactions.accepted").increment();
            return new SubmissionResult.Created(candidate);
        }

        Transaction existing = repository.findByIdempotencyKey(clientId, idempotencyKey)
                .orElseThrow(() -> new IllegalStateException("conflicting row vanished for key " + idempotencyKey));
        if (!existing.requestHash().equals(hash)) {
            meters.counter("riskstream.transactions.idempotency.conflicts").increment();
            throw new IdempotencyConflictException(idempotencyKey);
        }
        meters.counter("riskstream.transactions.idempotency.replays").increment();
        return new SubmissionResult.Replayed(existing);
    }

    @Transactional(readOnly = true)
    public Optional<Transaction> find(UUID id) {
        return repository.findById(id);
    }

    @Transactional(readOnly = true)
    public List<Transaction> history(String accountId, int limit) {
        return repository.findByAccount(accountId, Math.clamp(limit, 1, 200));
    }

    static TransactionSubmitted toEvent(UUID eventId, Transaction t) {
        NewTransaction d = t.details();
        return new TransactionSubmitted(TransactionSubmitted.CURRENT_SCHEMA_VERSION, eventId, t.id(), d.accountId(),
                d.amountMinor(), d.currency(), d.merchantId(), d.merchantName(), d.merchantCategory(), d.country(),
                d.deviceId(), d.latitude(), d.longitude(), d.description(), d.occurredAt(), t.receivedAt());
    }
}
