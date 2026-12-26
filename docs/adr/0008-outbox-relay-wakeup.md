# ADR 0008: Wake the outbox relay on commit

Status: accepted

## Context
Load tests showed a submit-to-decision median of 70 to 94 ms at low load. Measurement attributed about 60 ms of it to
transaction-service's outbox relay, a `@Scheduled(fixedDelay = 100ms)` poll (details in `docs/PERFORMANCE.md`).
Shortening the poll would only trade latency for idle database queries.

## Decision
- `OutboxWriter` registers an `afterCommit` callback that signals `OutboxRelay.wakeup()`.
- The relay is a `SmartLifecycle` loop on a virtual thread. It drains when signalled, or every `poll-interval`
  (100 ms) as a safety net for other instances' rows and missed signals. A `linger` (10 ms since the previous drain)
  coalesces bursts into batches. Signals arriving during a drain collapse into one.
- All existing guarantees stay: single publisher via advisory lock, `seq` order, stop at the first failed send,
  at-least-once delivery.
- `riskstream.outbox.wakeup-on-commit` keeps the old behaviour available for A/B measurement. It defaults to
  `true` in transaction-service (on the decision path) and `false` in risk-engine, whose outbox only feeds
  case-service and whose eager wakeups competed with the consumer for the database at 500 req/s.

## Consequences
- Median decision latency fell from 67.4 to 86.7 ms to 10.6 to 28.9 ms across all measured runs. Tail latency did not
  improve reliably (see `docs/PERFORMANCE.md`).
- A wakeup only reaches the relay in the same JVM. With several replicas, rows written by a replica that does not
  hold the lock wait for the lock holder's next drain (at most one poll interval).
- Tests: `OutboxWakeupIT` (published within 3 s with a 30 s poll interval), `OutboxDeliveryIT` unchanged and passing.
