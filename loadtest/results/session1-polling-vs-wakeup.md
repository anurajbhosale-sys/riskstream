# Session 1: pure polling (wakeup-on-commit=false for both relays) vs wake on commit (true for both)

Rounding note: this session used round() to 0.1 ms; session 2 truncates.

### wakeup-false-200 (20261226134142)
- Settings: k6 constant-arrival-rate 200 req/s for 60s, 200000 accounts, 6 partitions, 1 replica per service, trace sampling 0.1, outbox wakeup-on-commit=false
- Host: Apple M4; Docker: 10 CPUs, 8319504384 bytes RAM
- HTTP: 12001 requests (incl. 1 login), 12000 submits returned 201, 0 iterations dropped by k6; accept latency p50 0.81 ms, p95 3.21 ms, p99 10.56 ms
- Decisions: 12000 of 12000 decided (0 REVIEW/DECLINE); throughput 199.8 decisions/s (first accept to last decision: 60.07s)
- Submit-to-decision latency: p50 67.4 ms, p95 111.9 ms, p99 144.8 ms, max 467.4 ms
### wakeup-false-500 (20261226134244)
- Settings: k6 constant-arrival-rate 500 req/s for 60s, 200000 accounts, 6 partitions, 1 replica per service, trace sampling 0.1, outbox wakeup-on-commit=false
- Host: Apple M4; Docker: 10 CPUs, 8319504384 bytes RAM
- HTTP: 29975 requests (incl. 1 login), 29974 submits returned 201, 27 iterations dropped by k6; accept latency p50 0.78 ms, p95 4.59 ms, p99 35.75 ms
- Decisions: 29974 of 29974 decided (0 REVIEW/DECLINE); throughput 499.1 decisions/s (first accept to last decision: 60.06s)
- Submit-to-decision latency: p50 83.3 ms, p95 177.0 ms, p99 323.3 ms, max 673.3 ms
### wakeup-true-200 (20261226134443)
- Settings: k6 constant-arrival-rate 200 req/s for 60s, 200000 accounts, 6 partitions, 1 replica per service, trace sampling 0.1, outbox wakeup-on-commit=true
- Host: Apple M4; Docker: 10 CPUs, 8319504384 bytes RAM
- HTTP: 12002 requests (incl. 1 login), 12001 submits returned 201, 0 iterations dropped by k6; accept latency p50 1.11 ms, p95 3.87 ms, p99 14.38 ms
- Decisions: 12001 of 12001 decided (0 REVIEW/DECLINE); throughput 200.1 decisions/s (first accept to last decision: 59.99s)
- Submit-to-decision latency: p50 10.6 ms, p95 17.7 ms, p99 51.0 ms, max 185.9 ms
### wakeup-true-500 (20261226134544)
- Settings: k6 constant-arrival-rate 500 req/s for 60s, 200000 accounts, 6 partitions, 1 replica per service, trace sampling 0.1, outbox wakeup-on-commit=true
- Host: Apple M4; Docker: 10 CPUs, 8319504384 bytes RAM
- HTTP: 29968 requests (incl. 1 login), 29967 submits returned 201, 34 iterations dropped by k6; accept latency p50 0.93 ms, p95 4.06 ms, p99 19.67 ms
- Decisions: 29967 of 29967 decided (0 REVIEW/DECLINE); throughput 499.4 decisions/s (first accept to last decision: 60.01s)
- Submit-to-decision latency: p50 12.7 ms, p95 162.6 ms, p99 549.0 ms, max 948.0 ms
