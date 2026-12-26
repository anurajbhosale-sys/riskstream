package io.riskstream.transaction.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.riskstream.contracts.Topics;
import io.riskstream.transaction.outbox.OutboxWriter;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class TransactionServiceTest {

    final Instant now = Instant.parse("2026-03-01T12:00:00Z");
    final TransactionRepository repo = mock(TransactionRepository.class);
    final OutboxWriter outbox = mock(OutboxWriter.class);
    final TransactionService service = new TransactionService(repo, outbox, Clock.fixed(now, ZoneOffset.UTC),
            new SimpleMeterRegistry());

    NewTransaction tx(long amount, Instant at) {
        return new NewTransaction("acc-7", amount, "USD", "m", "n", "5411", "US", "d", 0, 0, "", at);
    }

    @Test
    void newKeyWritesTransactionAndOutboxEventKeyedByAccount() {
        when(repo.insertIfAbsent(any())).thenReturn(true);
        SubmissionResult r = service.submit("gw", "k1", tx(500, now.minusSeconds(1)));
        assertThat(r).isInstanceOf(SubmissionResult.Created.class);
        verify(outbox).append(any(UUID.class), eq(r.transaction().id()), eq(Topics.TRANSACTIONS), eq("acc-7"),
                eq("TransactionSubmitted"), eq(1), any());
    }

    @Test
    void sameKeySamePayloadReplaysWithoutWritingOutbox() {
        NewTransaction d = tx(500, now.minusSeconds(1));
        Transaction existing = new Transaction(UUID.randomUUID(), "gw", "k1", RequestHasher.hash(d), d, now);
        when(repo.insertIfAbsent(any())).thenReturn(false);
        when(repo.findByIdempotencyKey("gw", "k1")).thenReturn(Optional.of(existing));
        SubmissionResult r = service.submit("gw", "k1", d);
        assertThat(r).isInstanceOf(SubmissionResult.Replayed.class);
        assertThat(r.transaction().id()).isEqualTo(existing.id());
        verify(outbox, never()).append(any(), any(), anyString(), anyString(), anyString(), anyInt(), any());
    }

    @Test
    void sameKeyDifferentPayloadIsRejected() {
        NewTransaction original = tx(500, now.minusSeconds(1));
        Transaction existing = new Transaction(UUID.randomUUID(), "gw", "k1", RequestHasher.hash(original),
                original, now);
        when(repo.insertIfAbsent(any())).thenReturn(false);
        when(repo.findByIdempotencyKey("gw", "k1")).thenReturn(Optional.of(existing));
        assertThatThrownBy(() -> service.submit("gw", "k1", tx(999, now.minusSeconds(1))))
                .isInstanceOf(IdempotencyConflictException.class);
    }

    @Test
    void rejectsTransactionsDatedInTheFuture() {
        assertThatThrownBy(() -> service.submit("gw", "k1", tx(500, now.plusSeconds(600))))
                .isInstanceOf(InvalidTransactionException.class);
    }

    @Test
    void allowsSmallClockSkew() {
        when(repo.insertIfAbsent(any())).thenReturn(true);
        assertThat(service.submit("gw", "k1", tx(500, now.plusSeconds(60))))
                .isInstanceOf(SubmissionResult.Created.class);
    }
}
