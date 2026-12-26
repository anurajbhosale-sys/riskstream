### warmup-C-wakeup-tx (20261226135346)
- Settings: k6 constant-arrival-rate 100 req/s for 20s, 200000 accounts, 6 partitions, 1 replica per service, trace sampling 0.1, outbox wakeup-on-commit: transaction-service=true, risk-engine=false
- Host: Apple M4; Docker: 10 CPUs, 8319504384 bytes RAM
- HTTP: 2001 requests (incl. 1 login), 2000 submits returned 201, 0 iterations dropped by k6; accept latency p50 3.06 ms, p95 17.6 ms, p99 57.57 ms
- Decisions: 2000 of 2000 decided (0 REVIEW/DECLINE); throughput 100.8 decisions/s (first accept to last decision: 19.836s)
- Submit-to-decision latency: p50 14.1 ms, p95 533.0 ms, p99 843.1 ms, max 978.0 ms
