# Performance

All numbers below were measured on one laptop with every component (three services, Postgres, Kafka, Redis,
Prometheus, k6) running in Docker at the same time. They show relative behaviour on this machine, not production
capacity. Raw per-run outputs are in [`loadtest/results/`](../loadtest/results).

## Setup

| | |
|---|---|
| Host | Apple M4, 10 cores, 16 GB RAM |
| Docker | 10 CPUs, 8,319,504,384 bytes RAM available to Docker |
| Topology | 1 replica per service, Postgres 18 + pgvector, Kafka 4.4 (KRaft, 1 broker), Redis 8.12, 6 partitions, risk-engine consumer concurrency 3 |
| Load | k6 2.4.0, `constant-arrival-rate`, 60 s per run after a 20 s warm-up at 100 req/s, each configuration on a fresh stack (`docker compose down -v`) |
| Traffic | 200,000 synthetic accounts, random amounts 2.00 to 302.00, `occurredAt = now` ([`loadtest/submit.js`](../loadtest/submit.js)). This produced 0 REVIEW/DECLINE decisions in every run, so these numbers are for the scoring path, not case handling |
| Tracing | sampled at 10 % |
| Harness | [`loadtest/run.sh`](../loadtest/run.sh) and [`loadtest/compare.sh`](../loadtest/compare.sh) |

**Decision latency** is `decided_at - received_at` for every transaction in the run, read from risk-engine's
database after it drains: transaction-service accept, outbox, Kafka, consume, Redis features, rules (live and
shadow), decision commit. Percentiles are computed by Postgres (`percentile_cont`) over all rows and truncated to
0.1 ms in session 2. Session 1 rounded to 0.1 ms. **Throughput** is decisions / (last decision - first accept),
truncated. Every accepted transaction was decided in every run listed here (no loss).

## The bottleneck: a polling outbox relay

The first runs showed a median decision latency of 70 to 94 ms even at 100 req/s, when no component was busy.
Per-stage measurements at 600 req/s (exploratory profile, see below):

- `published_at - created_at` in transaction-service's outbox: **p50 59.4 ms, p95 107.8 ms, p99 148.5 ms** (this
  query also picked up rows from the preceding 300 req/s run);
- risk-engine listener time per record: about 3.2 ms on average (`spring_kafka_listener_seconds_sum / _count`), of
  which Redis features averaged 1.9 ms (`riskstream_features_latency_seconds`).

So about 60 ms of the median was spent waiting for `OutboxRelay`'s fixed-delay 100 ms `@Scheduled` poll, plus
the batch it then sent. The scoring work itself took a few milliseconds.

**Fix** ([ADR 0008](adr/0008-outbox-relay-wakeup.md)): after a transaction commits an outbox row,
`OutboxWriter` signals the relay (`TransactionSynchronization.afterCommit`). The relay runs a dedicated loop that
drains on a signal, or every poll interval as a safety net, with a 10 ms linger since the previous drain so
commits that arrive together still go out as one batch. Ordering, the single-publisher lock and
at-least-once delivery are unchanged. `OutboxWakeupIT` proves events are published within 3 s while the poll interval
is set to 30 s; the broker-outage test still passes.

## Before and after

Both modes run identical code; `wakeup-on-commit` is a configuration flag, so only the relay behaviour differs.

### Session 2 (truncated values)

| Configuration | Rate | Throughput (decisions/s) | p50 | p95 | p99 | max |
|---|---|---|---|---|---|---|
| A: both relays poll every 100 ms (before) | 200 req/s | 199.1 | 81.1 ms | 583.5 ms | 888.2 ms | 1941.6 ms |
| B: both relays wake on commit | 200 req/s | 199.9 | 11.6 ms | 24.2 ms | 51.4 ms | 190.3 ms |
| C: transaction-service wakes, risk-engine polls (default) | 200 req/s | 199.8 | 11.4 ms | 29.5 ms | 382.9 ms | 668.6 ms |
| A: before | 500 req/s | 499.2 | 86.7 ms | 300.6 ms | 676.4 ms | 1059.4 ms |
| B: wake both | 500 req/s | 499.9 | 28.9 ms | 466.8 ms | 713.9 ms | 1003.9 ms |
| C: default | 500 req/s | 499.9 | 16.5 ms | 263.4 ms | 440.7 ms | 898.1 ms |

### Session 1 (rounded to 0.1 ms; A and B only)

| Configuration | Rate | Throughput (decisions/s) | p50 | p95 | p99 | max |
|---|---|---|---|---|---|---|
| A: poll (before) | 200 req/s | 199.8 | 67.4 ms | 111.9 ms | 144.8 ms | 467.4 ms |
| B: wake both | 200 req/s | 200.1 | 10.6 ms | 17.7 ms | 51.0 ms | 185.9 ms |
| A: poll (before) | 500 req/s | 499.1 | 83.3 ms | 177.0 ms | 323.3 ms | 673.3 ms |
| B: wake both | 500 req/s | 499.4 | 12.7 ms | 162.6 ms | 549.0 ms | 948.0 ms |

### What the numbers support

- **Median decision latency** fell from 67.4 to 86.7 ms (polling) to 10.6 to 28.9 ms (wake on commit) in every run, at
  both rates. This is the reproducible result.
- **Throughput** was unchanged: the system kept up with the offered load (199 to 200 and 499 to 500 decisions/s) in
  both modes. 500 req/s is not a saturation point; higher rates were not measured on the realistic profile.
- **Tail latency (p95/p99) is not a claim.** It varied between sessions by more than the effect: polling's p99 at
  200 req/s was 144.8 ms in session 1 and 888.2 ms in session 2. At 500 req/s, waking *both* relays had a worse p99
  than polling in both sessions (549.0 vs 323.3 ms; 713.9 vs 676.4 ms). The likely cause is risk-engine's own relay
  firing after every decision and competing with the consumer for riskdb. That relay is not on the decision path, so
  the default (C) wakes only transaction-service's relay. C had the lowest p95/p99 of the three configurations at
  500 req/s in session 2, but that is a single run.

## Second finding: review storms (exploratory runs, discarded)

The first load profile used 2,000 accounts. At 600 req/s that is about 18 transactions per account per minute, so
`VELOCITY_1H` fired for most accounts: in one 600 req/s run, 23,602 of 35,600 transactions went to REVIEW, and after
the exploratory runs 103,478 cases were awaiting review. case-service started an investigation for every case on an
unbounded virtual-thread executor, all contending for the shared Postgres. Decision latency collapsed (the worst
run: p50 23,811.5 ms, throughput 321.7 decisions/s against 600 offered). These runs were not representative of real traffic and are not used above, but they exposed a
real defect. **Fix:** investigations are now limited by a semaphore (`riskstream.agent.max-concurrent`, default 4).
Cases over capacity stay OPEN, and the sweeper picks them up. Case throughput under load was not re-measured.

## Not measured

- Throughput ceiling on this profile (rates above 500 req/s).
- Multi-replica scaling, real LLM latency (the stub agent runs in about 1 ms), case-service under sustained
  review load after the concurrency cap.

## Reproduce

```bash
./loadtest/compare.sh                       # fresh stack per configuration, writes loadtest/results/*.md
RATE=300 DURATION=60s ./loadtest/run.sh x   # one run against an already running stack
```
