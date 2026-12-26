# ADR 0006: AI investigation agent guardrails

Status: accepted

## Context
case-service uses an LLM to summarise a case and suggest an outcome. Transaction text (merchant name, memo) is
attacker-controlled and ends up in the prompt. LLMs can invent facts, return malformed output, be slow, or be
unavailable. A fraud decision affects real customers.

## Decision
1. **Advice only.** The agent produces `{summary, evidenceIds, recommendation, confidence}`. Only an analyst can
   move a case to APPROVED or REJECTED (`POST /api/cases/{id}/decision`, role ANALYST). The AI recommendation is
   stored next to the human decision in the audit log (`agreedWithAi`).
2. **Read-only, case-scoped tools.** `InvestigationTools` only runs SELECTs (enforced by an ArchUnit rule that
   forbids `JdbcClient...update()` in the tool classes). The tools exposed to the model (`AgentToolset`) take no
   account or case id, so the model cannot read other accounts. Agent classes cannot depend on repositories,
   the audit log or Kafka (ArchUnit).
3. **Retrieval first.** The orchestrator gathers the evidence pack (transaction, triggered rules, pgvector-similar
   decided cases, account history) before calling the model. Every item has a typed id (`txn:`, `rule:`,
   `case:`), and everything the model may cite is recorded in an `EvidenceLedger`.
4. **Validated structured output.** `OutputValidator` enforces the schema (summary length, enum, confidence in
   [0, 1], 1 to 20 unique ids) and **grounding**: any cited id not in the ledger rejects the output.
5. **Untrusted text handling.** Free text is escaped (`<` `>` `&`, control characters), truncated to 300 chars, and
   fenced in `<untrusted_text>` blocks that the system prompt declares to be data. `InjectionDetector` flags
   common injection patterns; a flagged case has its confidence capped at 0.5 and shows a warning to the analyst.
   Detection is a signal, not the defence: points 1, 2 and 4 hold even if detection misses.
6. **Resilience.** Resilience4j TimeLimiter (20 s) and circuit breaker `llm` wrap the call. On timeout, open
   circuit, provider error, unparseable or rejected output, a deterministic fallback summary built only from
   trusted fields is stored with recommendation ESCALATE, confidence 0 and the fallback reason.
7. **Provider by environment.** `RISKSTREAM_LLM_PROVIDER=stub|openai|anthropic` (default `stub`). The stub is a
   deterministic nearest-precedent agent that never reads free text and needs no key; every stored
   investigation and every eval report says which provider produced it. The Anthropic default model is
   `claude-opus-5-5` (override with `RISKSTREAM_LLM_MODEL`).

## Consequences
- Tests: `GuardedInvestigatorTest` (fabricated evidence rejected, timeout, breaker opening after 3 failures,
  invalid JSON, confidence cap), `SpringAiInvestigationAgentTest` (the real Spring AI client against a scripted
  model that obeys an injection: blocked), `PromptBuilderTest` (untrusted text cannot close its fence),
  `InjectionDetectorTest`, `CaseFlowIT` (injected memo end to end: flagged, capped, human decides).
- `AgentEvalIT` measures schema validity, grounding and recommendation accuracy on held-out labelled cases.
  Those numbers are **stub** results; no real-LLM evaluation was run for this build.
- Validation can discard a correct answer that cited something sloppily; the fallback keeps the case moving.
