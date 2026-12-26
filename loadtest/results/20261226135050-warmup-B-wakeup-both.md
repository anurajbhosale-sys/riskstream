### warmup-B-wakeup-both (20261226135050)
- Settings: k6 constant-arrival-rate 100 req/s for 20s, 200000 accounts, 6 partitions, 1 replica per service, trace sampling 0.1, outbox wakeup-on-commit: transaction-service=true, risk-engine=true
- Host: Apple M4; Docker: 10 CPUs, 8319504384 bytes RAM
- HTTP: 2002 requests (incl. 1 login), 2001 submits returned 201, 0 iterations dropped by k6; accept latency p50 3.67 ms, p95 14.6 ms, p99 39.59 ms
- Decisions: 2001 of 2001 decided (0 REVIEW/DECLINE); throughput 100.6 decisions/s (first accept to last decision: 19.889s)
- Submit-to-decision latency: p50 14.5 ms, p95 442.2 ms, p99 684.0 ms, max 1029.5 ms
