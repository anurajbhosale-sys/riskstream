# Architecture decision records

| # | Decision |
|---|---|
| [0001](0001-transactional-outbox.md) | Publish events through a transactional outbox (single publisher, ordered, at-least-once) |
| [0002](0002-idempotency-keys.md) | Idempotency-Key via `INSERT ... ON CONFLICT`, safe under concurrent duplicates |
| [0003](0003-kafka-keying-and-consumer-semantics.md) | Key by account; idempotent consumer, blocking retries, DLT and replay |
| [0004](0004-redis-failure-behavior.md) | Explicit degraded scoring when Redis is unavailable |
| [0005](0005-shadow-mode.md) | Shadow mode for candidate rulesets |
| [0006](0006-ai-agent-guardrails.md) | AI investigation agent guardrails |
| [0007](0007-auth-and-service-boundaries.md) | JWT auth, roles and service boundaries |
| [0008](0008-outbox-relay-wakeup.md) | Wake the outbox relay on commit (the measured bottleneck) |
