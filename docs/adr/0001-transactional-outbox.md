# ADR 0001: Publish events through a transactional outbox

Status: accepted

## Context
transaction-service must store a transaction and publish `TransactionSubmitted`. Writing to Postgres and then
calling Kafka is a dual write: a crash or broker outage between the two leaves a stored transaction with no event,
or an event for a transaction that rolled back. risk-engine has the same problem when it stores a decision and
publishes `RiskDecisionMade`.

## Decision
- The business row and an `outbox` row are inserted in the same database transaction (`OutboxWriter` requires an
  existing transaction: `Propagation.MANDATORY`).
- `OutboxRelay` polls unpublished rows in `seq` order every 100 ms and sends them with an idempotent producer
  (`acks=all`). It marks rows published only after the broker acknowledges.
- Only one relay publishes at a time (`pg_try_advisory_xact_lock`), so running several replicas cannot reorder
  events for the same key.
- A batch stops at the first failed send. Later rows in that batch may already have been sent; they are re-sent
  on the next tick. Delivery is therefore **at-least-once**, and consumers deduplicate.
- The producer is configured to fail fast (`max.block.ms=5000`) so a broker outage does not pin a DB
  transaction for a minute.
- The W3C `traceparent` is stored with the row so a trace continues across the asynchronous hop.
- Published rows are purged after one hour.

## Consequences
- The API stays available during a Kafka outage; events queue in Postgres (`riskstream.outbox.pending` gauge).
  Proven by `OutboxDeliveryIT.brokerOutageLosesNoEvents`.
- Polling adds up to one poll interval of latency and some DB load. CDC (Debezium) would remove the polling
  but adds an extra moving part; it is the right move at higher scale.
- The single-publisher lock caps outbox throughput at one relay. Partitioning the outbox by key hash with one
  lock per shard is the next step if that becomes the bottleneck.
