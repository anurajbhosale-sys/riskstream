# ADR 0003: Key by account, idempotent consumer, retries, dead-letter topic

Status: accepted

## Context
Velocity, device and travel features depend on the order of one account's transactions. Kafka only orders
within a partition. Delivery from the outbox is at-least-once, and consumers can be redelivered a record after a
rebalance or crash.

## Decision
- **Keying.** `transactions.v1` and `decisions.v1` are keyed by `accountId`. All events for an account go to one
  partition and are handled by one consumer thread at a time. Parallelism = partition count (6 by default),
  so a hot account cannot be spread out, which is the price of ordering.
- **Idempotent consumer.** `decisions.transaction_id` is the primary key. `DecisionService` checks for an existing
  decision first (cheap path for redeliveries), and the insert uses `ON CONFLICT DO NOTHING`; the outbox row is
  written only when the insert wins. Redis feature writes are idempotent too (sorted-set member derived from the
  event, `HSETNX` for devices), and features always exclude the transaction itself, so recomputing them on
  redelivery gives the same answer.
- **Retries.** Spring Kafka `DefaultErrorHandler` with exponential backoff (200 ms x2, capped at 5 s, 4 retries),
  in-process and blocking the partition, which keeps order.
- **Dead-letter topic.** After retries, or immediately for a `PoisonMessageException` (unparseable JSON, contract
  violation, unknown schema version), the record goes to `transactions.v1.dlt` on the same partition number, with
  Spring's exception headers. The offset is committed so one bad record never blocks its partition.
- **Replay.** A separate listener copies DLT records into `dead_letters`. `POST /api/admin/dead-letters/replay`
  (ADMIN) republishes chosen records to the original topic. Replaying twice is safe because the consumer is
  idempotent.

## Consequences
- Tests: `DecisionPipelineIT` (3 deliveries plus 8 concurrent `process` calls give one decision and one event),
  `PoisonAndRetryIT` (three kinds of poison reach the DLT while a valid record behind them on the same partition is
  still decided; a transient failure is attempted 5 times, dead-lettered, then replayed into exactly one decision).
- Blocking retries add latency to the other accounts on the same partition while a record backs off. Non-blocking
  retry topics would avoid that but give up per-key ordering, so they are not used.
- During a long database outage, records will be dead-lettered after about 3 s of retries. That is deliberate (the
  partition keeps moving, nothing is lost), and replay is the recovery path. Pausing the container on DB health
  is the next refinement.
