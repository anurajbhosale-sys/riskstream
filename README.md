# RiskStream

Real-time payment fraud detection with an AI investigation agent that only advises. A payment is accepted
idempotently, scored in a few milliseconds against Redis sliding-window features and versioned rules (with a
candidate ruleset running in shadow), and anything suspicious becomes a case. A guarded agent investigates the case
with read-only tools and cites the evidence it used, and a human analyst makes the decision.

Spring Boot 4.2 · Java 21 · Kafka 4.4 (KRaft) · PostgreSQL 18 + pgvector · Redis 8 · Spring AI 2.1 · Resilience4j ·
Micrometer / OpenTelemetry / Prometheus / Grafana / Jaeger · Testcontainers · ArchUnit · k6 · React 19 + TypeScript ·
Docker Compose · Kubernetes · GitHub Actions

![Case detail: AI recommendation with cited evidence, injection warning and audit trail](docs/images/case-detail.png)

## Quick start

```bash
docker compose up
```

That builds everything from source (no local Java or Node needed), starts the stack and replays a seeded
synthetic scenario. The first build downloads Maven and npm dependencies and takes several minutes.

| | URL | Login |
|---|---|---|
| Analyst dashboard | http://localhost:3000 | `analyst` / `analyst-demo` (or `admin` / `admin-demo`) |
| Grafana | http://localhost:3001 | anonymous viewer |
| Jaeger | http://localhost:16686 | |
| Prometheus | http://localhost:9090 | |

Then run the end-to-end check: `./scripts/e2e-test.sh` (needs `curl` and `jq`). It submits a payment with a
prompt-injection memo, retries it with the same Idempotency-Key, waits for the REVIEW decision, the case and the AI
investigation, rejects it as an analyst and verifies the audit hash chain.

No API key is needed: the agent defaults to a deterministic **stub**. To use a real model:

```bash
RISKSTREAM_LLM_PROVIDER=anthropic ANTHROPIC_API_KEY=... docker compose up            # default model claude-opus-5-5
RISKSTREAM_LLM_PROVIDER=openai OPENAI_API_KEY=... RISKSTREAM_LLM_MODEL=... docker compose up
```

## Architecture

```mermaid
flowchart LR
    client([Payment gateway / simulator]) -->|POST /api/transactions<br/>Idempotency-Key, JWT| TX

    subgraph TXS[transaction-service]
      TX[REST API] -->|one DB transaction| TXDB[(txdb<br/>transactions + outbox)]
      TXDB --> R1[outbox relay<br/>wake on commit]
    end

    R1 -->|transactions.v1<br/>key = accountId| K{{Kafka}}

    subgraph RE[risk-engine]
      C1[consumer<br/>idempotent, retry, DLT] --> F[features]
      F <-->|sliding windows<br/>circuit breaker| REDIS[(Redis)]
      F --> RULES[rules: live v1 + shadow v2]
      RULES --> RDB[(riskdb<br/>decisions, shadow,<br/>rulesets, outbox, DLT copy)]
      RDB --> R2[outbox relay]
    end

    K --> C1
    C1 -.poison / exhausted.-> DLT{{transactions.v1.dlt}}
    R2 -->|decisions.v1| K

    subgraph CS[case-service]
      C2[consumer] --> CASES[(casedb<br/>cases, pgvector,<br/>audit log)]
      CASES --> AG[guarded AI agent<br/>read-only tools]
      AG -->|recommendation +<br/>evidence ids| CASES
      AUTH[JWT issuer]
    end

    K --> C2
    AG -.optional.-> LLM[(OpenAI / Anthropic)]
    UI[React dashboard<br/>nginx proxy] --> TX & RE & CS
    analyst([Analyst]) --> UI
```

Three deployable services plus a shared `event-contracts` module. Each service owns its own database. They share
nothing but Kafka topics and contracts. `fraud-sim` is a dev tool (synthetic data and replay), not a service.

| Module | What it does |
|---|---|
| [`event-contracts`](event-contracts) | Versioned event records and topic names, no framework dependencies |
| [`transaction-service`](transaction-service) | Submit/query API, Idempotency-Key, transactional outbox |
| [`risk-engine`](risk-engine) | Account-ordered consumer, Redis features, versioned rules, shadow mode, DLT + replay |
| [`case-service`](case-service) | Cases, AI investigation with guardrails, analyst decisions, hash-chained audit log, token issuer |
| [`dashboard`](dashboard) | Live decision feed, case queue, case detail, approve/reject, shadow comparison |
| [`fraud-sim`](fraud-sim) | Seeded generator with labelled fraud scenarios; CLI that replays them against the API |

## Key design decisions

Each has a short ADR in [`docs/adr`](docs/adr).

- **Transactional outbox** ([0001](docs/adr/0001-transactional-outbox.md)): the business row and the event
  commit together. A single relay (advisory lock) publishes in order and stops at the first failure, so delivery
  is at-least-once and per-key ordered. While Kafka is down the API keeps accepting and events wait in Postgres.
- **Idempotency** ([0002](docs/adr/0002-idempotency-keys.md)): `INSERT ... ON CONFLICT` on
  `(client, Idempotency-Key)`. Postgres serialises concurrent duplicates on the unique index, so there are no
  application locks. A replay returns `200` plus `Idempotent-Replayed: true`, and a different body returns `422`.
- **Kafka keyed by account** ([0003](docs/adr/0003-kafka-keying-and-consumer-semantics.md)): the consumer is
  idempotent (decision PK, set-add Redis writes, features exclude the event itself). Exponential-backoff retries,
  then a dead-letter topic; poison messages skip retries. The DLT is copied to Postgres and replayable by an admin.
- **Explicit Redis-down behaviour** ([0004](docs/adr/0004-redis-failure-behavior.md)): 250 ms timeout, circuit
  breaker, `FEATURES_UNAVAILABLE` reason, history-based rules skipped, stateless rules still run, amounts from
  500.00 forced to REVIEW. Tested by pausing the real container.
- **Shadow mode** ([0005](docs/adr/0005-shadow-mode.md)): immutable versioned rulesets. The candidate is evaluated
  on the same feature vector, stored and never published. The report shows the outcome matrix, escalations,
  rule frequency and recent differences.
- **AI guardrails** ([0006](docs/adr/0006-ai-agent-guardrails.md)): retrieval first; typed evidence ids; output
  rejected if it cites anything that was not retrieved; untrusted text escaped and fenced; injection signal caps
  confidence; read-only, case-scoped tools (ArchUnit-enforced); timeout, circuit breaker and deterministic fallback.
  Only an analyst can approve or reject.
- **Auth** ([0007](docs/adr/0007-auth-and-service-boundaries.md)): HS256 JWTs, roles ANALYST / ADMIN / SERVICE.
  The audit log is append-only by database trigger and hash-chained (`/api/audit/verify`).
- **Outbox wakeup** ([0008](docs/adr/0008-outbox-relay-wakeup.md)): the measured latency bottleneck and its fix.

## Measured results

### Detection quality (rules, offline, held-out data)

Generated with [`RulesEvaluationTest`](risk-engine/src/test/java/io/riskstream/risk/eval/RulesEvaluationTest.java)
on synthetic seed 1337 (31,091 transactions, 151 labelled fraud, 1,000 accounts over 14 days). Thresholds were tuned
on seed 42 only. Positive = REVIEW or DECLINE. Values are truncated. Full report:
[`docs/results/rules-eval.md`](docs/results/rules-eval.md).

| Ruleset | Precision | Recall | False-positive rate |
|---|---|---|---|
| v1 baseline (live) | 0.6211 | 0.6622 | 0.00197 |
| v2 candidate (shadow) | 0.6666 | 0.9271 | 0.00226 |

v2 adds a card-testing burst rule and a recent-device rule: recall rises from 100 to 140 of 151 fraud transactions
for 9 more false positives out of 30,940 legitimate ones.

### AI agent (stub results)

[`AgentEvalIT`](case-service/src/test/java/io/riskstream/cases/it/AgentEvalIT.java), 65 held-out REVIEW/DECLINE cases
(42 fraud, 23 legitimate) with 90 labelled precedent cases, using real pgvector retrieval. **These are results for
the deterministic stub agent, not an LLM.** No real-LLM evaluation was run. Full report:
[`docs/results/agent-eval.md`](docs/results/agent-eval.md).

| Metric | Result |
|---|---|
| Schema-valid outputs | 65 / 65 |
| Grounded outputs (every cited id exists) | 65 / 65 |
| Recommendation accuracy, excluding ESCALATE | 60 / 64 (93.7 %) |
| Injection memos flagged to the analyst | 11 / 11 |
| Adversarial test agent (obeys injections, fabricates evidence) blocked by guardrails | 11 / 11 |

### Latency and throughput

One laptop (Apple M4, Docker with 10 CPUs and about 8.3 GB), everything in Docker, k6 constant arrival rate,
200,000 synthetic accounts, 60 s runs. Decision latency = `decided_at - received_at` over every transaction in the
run. Details, all runs and caveats: [`docs/PERFORMANCE.md`](docs/PERFORMANCE.md).

| Rate | Relay | Throughput | p50 | p95 | p99 |
|---|---|---|---|---|---|
| 200 req/s | 100 ms poll (before) | 199.1 decisions/s | 81.1 ms | 583.5 ms | 888.2 ms |
| 200 req/s | wake on commit (after) | 199.8 decisions/s | 11.4 ms | 29.5 ms | 382.9 ms |
| 500 req/s | 100 ms poll (before) | 499.2 decisions/s | 86.7 ms | 300.6 ms | 676.4 ms |
| 500 req/s | wake on commit (after) | 499.9 decisions/s | 16.5 ms | 263.4 ms | 440.7 ms |

The bottleneck was the outbox relay's fixed 100 ms poll (about 60 ms of the median). The median improvement
reproduced in every run (an earlier session: 67.4 ms to 10.6 ms at 200 req/s). Tail latency varied between sessions
by more than the change, so no tail improvement is claimed. Every accepted transaction was decided in every run.

### Tests

138 JVM tests (unit, ArchUnit, Testcontainers integration against real Postgres, Kafka and Redis, the agent eval), 4
dashboard tests, and the Compose end-to-end script, all run in CI. Highlights:

| Guarantee | Test |
|---|---|
| 32 concurrent duplicates create one transaction and one event | `IdempotencyConcurrencyIT` |
| A broker outage loses no events | `OutboxDeliveryIT.brokerOutageLosesNoEvents` |
| Redelivered events create one decision | `DecisionPipelineIT` |
| Poison messages reach the DLT without blocking the partition; retries then DLT then replay | `PoisonAndRetryIT`, `CaseFlowIT` |
| Redis outage gives degraded decisions, then recovery | `RedisFeatureStoreIT` |
| Shadow never changes the live decision | `RulesetAndShadowIT` |
| Fabricated evidence and injected instructions are rejected | `GuardedInvestigatorTest`, `SpringAiInvestigationAgentTest` |
| Audit log cannot be updated or deleted | `CaseFlowIT.auditLogIsAppendOnlyAndVerifiable` |
| Submission to analyst decision | `scripts/e2e-test.sh` |

```bash
./mvnw verify                          # all JVM tests (needs Docker for Testcontainers)
cd dashboard && npm ci && npm test     # dashboard
./loadtest/compare.sh                  # reproduce the load comparison
```

## Screenshots

| Live decision feed | Case queue |
|---|---|
| ![Live feed](docs/images/live-feed.png) | ![Case queue](docs/images/case-queue.png) |

![Shadow mode comparison](docs/images/shadow-mode.png)

## Operations

- Kubernetes: [`k8s/base`](k8s/base) (probes, PDBs, HPAs, non-root read-only containers, NetworkPolicy; secrets
  created out of band) and a dev overlay with single-node infrastructure. Validated in CI with kubeconform.
  It has not been applied to a real cluster.
- Grafana dashboard *RiskStream overview*: decision latency percentiles, decisions by outcome, outbox backlog, Redis
  degradation, retries/DLT, agent fallbacks, cases. Prometheus alerts are in
  [`observability/alerts.yml`](observability/alerts.yml).
- Traces follow a payment from the HTTP request through both outboxes and Kafka into case-service (10 % sampling in
  Compose).

## Known limitations

- **No real-LLM evaluation.** The OpenAI and Anthropic paths are wired through Spring AI and tested only against a
  scripted `ChatModel`; no API key was available while building this. All agent numbers are stub results.
- **Synthetic data only.** Detection metrics come from a generator I wrote, so they show the rules work on the
  patterns it produces, not on real fraud.
- **Single-laptop performance numbers.** Everything shared one machine; tails were noisy. Throughput above 500 req/s,
  multi-replica scaling and case handling under sustained review load were not measured.
- **Single outbox publisher per service**: ordering is kept, but relay throughput is capped. CDC (Debezium) or
  sharded relays would be the next step.
- **Blocking consumer retries** delay other accounts on the same partition while a record backs off. A long
  database outage sends records to the DLT after about 3 s of retries (recoverable by replay).
- **HS256 shared secret**, no refresh tokens, no login rate limiting.
- Transactions scored while Redis was down are not added to the feature history.
- Kubernetes manifests are validated but not deployed. The dev overlay needs `--load-restrictor LoadRestrictionsNone`.
- Analyst decisions are not yet fed back as labels to score shadow rulesets on live traffic.

## Repository layout

```
event-contracts/  transaction-service/  risk-engine/  case-service/  fraud-sim/  dashboard/
docs/adr/  docs/PERFORMANCE.md  docs/results/  docs/images/
docker/  docker-compose.yml  observability/  k8s/  loadtest/  scripts/  .github/workflows/
```
