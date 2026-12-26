# ADR 0002: Idempotency-Key handling that is safe under concurrent duplicates

Status: accepted

## Context
Payment clients retry on timeouts, and retries can arrive while the first attempt is still in flight. A
check-then-insert ("SELECT, and INSERT if absent") races: two requests both see nothing and both insert.

## Decision
- `Idempotency-Key` is a required header. Keys are scoped to the authenticated client (JWT `sub`), enforced by a
  unique constraint on `(client_id, idempotency_key)` in the `transactions` table itself, so there is no separate
  key table to keep in sync.
- Submission is a single `INSERT ... ON CONFLICT DO NOTHING`. Postgres makes a concurrent insert of the same key
  wait on the unique index until the first transaction commits or rolls back, so exactly one insert wins with no
  application locks.
- The loser reads the winner's row and compares a SHA-256 of the canonical request:
  - same hash: `200 OK` with the original body and `Idempotent-Replayed: true`;
  - different hash: `422 Unprocessable Content`.
- The outbox row is written only by the winner, so duplicates also never produce a second event.

## Consequences
- Proven by `IdempotencyConcurrencyIT`: 32 simultaneous requests with one key produce one row, one outbox event,
  one `201` and 31 `200`s (repeated 3 times).
- Keys never expire here. In production they would be purged after a retention window (e.g. 24 h), matching what
  clients are told.
- The stored response is rebuilt from the row rather than cached byte-for-byte, which is fine because the
  resource is immutable.
