# Session 2: A (poll), B (wake both), C (wake transaction-service only)

### A-poll-200 (20261226134807)
- Settings: k6 constant-arrival-rate 200 req/s for 60s, 200000 accounts, 6 partitions, 1 replica per service, trace sampling 0.1, outbox wakeup-on-commit: transaction-service=false, risk-engine=false
- Host: Apple M4; Docker: 10 CPUs, 8319504384 bytes RAM
- HTTP: 11967 requests (incl. 1 login), 11966 submits returned 201, 35 iterations dropped by k6; accept latency p50 1.46 ms, p95 56.48 ms, p99 326.71 ms
- Decisions: 11966 of 11966 decided (0 REVIEW/DECLINE); throughput 199.1 decisions/s (first accept to last decision: 60.082s)
- Submit-to-decision latency: p50 81.1 ms, p95 583.5 ms, p99 888.2 ms, max 1941.6 ms
### A-poll-500 (20261226134909)
- Settings: k6 constant-arrival-rate 500 req/s for 60s, 200000 accounts, 6 partitions, 1 replica per service, trace sampling 0.1, outbox wakeup-on-commit: transaction-service=false, risk-engine=false
- Host: Apple M4; Docker: 10 CPUs, 8319504384 bytes RAM
- HTTP: 30002 requests (incl. 1 login), 30001 submits returned 201, 0 iterations dropped by k6; accept latency p50 0.87 ms, p95 6.07 ms, p99 29.13 ms
- Decisions: 30001 of 30001 decided (0 REVIEW/DECLINE); throughput 499.2 decisions/s (first accept to last decision: 60.093s)
- Submit-to-decision latency: p50 86.7 ms, p95 300.6 ms, p99 676.4 ms, max 1059.4 ms
### B-wakeup-both-200 (20261226135112)
- Settings: k6 constant-arrival-rate 200 req/s for 60s, 200000 accounts, 6 partitions, 1 replica per service, trace sampling 0.1, outbox wakeup-on-commit: transaction-service=true, risk-engine=true
- Host: Apple M4; Docker: 10 CPUs, 8319504384 bytes RAM
- HTTP: 12002 requests (incl. 1 login), 12001 submits returned 201, 0 iterations dropped by k6; accept latency p50 1.65 ms, p95 5.99 ms, p99 13.52 ms
- Decisions: 12001 of 12001 decided (0 REVIEW/DECLINE); throughput 199.9 decisions/s (first accept to last decision: 60.009s)
- Submit-to-decision latency: p50 11.6 ms, p95 24.2 ms, p99 51.4 ms, max 190.3 ms
### B-wakeup-both-500 (20261226135213)
- Settings: k6 constant-arrival-rate 500 req/s for 60s, 200000 accounts, 6 partitions, 1 replica per service, trace sampling 0.1, outbox wakeup-on-commit: transaction-service=true, risk-engine=true
- Host: Apple M4; Docker: 10 CPUs, 8319504384 bytes RAM
- HTTP: 30002 requests (incl. 1 login), 30001 submits returned 201, 0 iterations dropped by k6; accept latency p50 1.93 ms, p95 6.96 ms, p99 30.18 ms
- Decisions: 30001 of 30001 decided (0 REVIEW/DECLINE); throughput 499.9 decisions/s (first accept to last decision: 60.012s)
- Submit-to-decision latency: p50 28.9 ms, p95 466.8 ms, p99 713.9 ms, max 1003.9 ms
### C-wakeup-tx-200 (20261226135408)
- Settings: k6 constant-arrival-rate 200 req/s for 60s, 200000 accounts, 6 partitions, 1 replica per service, trace sampling 0.1, outbox wakeup-on-commit: transaction-service=true, risk-engine=false
- Host: Apple M4; Docker: 10 CPUs, 8319504384 bytes RAM
- HTTP: 11993 requests (incl. 1 login), 11992 submits returned 201, 9 iterations dropped by k6; accept latency p50 1.43 ms, p95 6.43 ms, p99 170.3 ms
- Decisions: 11992 of 11992 decided (0 REVIEW/DECLINE); throughput 199.8 decisions/s (first accept to last decision: 60.010s)
- Submit-to-decision latency: p50 11.4 ms, p95 29.5 ms, p99 382.9 ms, max 668.6 ms
### C-wakeup-tx-500 (20261226135510)
- Settings: k6 constant-arrival-rate 500 req/s for 60s, 200000 accounts, 6 partitions, 1 replica per service, trace sampling 0.1, outbox wakeup-on-commit: transaction-service=true, risk-engine=false
- Host: Apple M4; Docker: 10 CPUs, 8319504384 bytes RAM
- HTTP: 30001 requests (incl. 1 login), 30000 submits returned 201, 0 iterations dropped by k6; accept latency p50 1.54 ms, p95 5.28 ms, p99 18.88 ms
- Decisions: 30000 of 30000 decided (0 REVIEW/DECLINE); throughput 499.9 decisions/s (first accept to last decision: 60.004s)
- Submit-to-decision latency: p50 16.5 ms, p95 263.4 ms, p99 440.7 ms, max 898.1 ms
