# Agent evaluation: STUB AGENT RESULTS

These numbers come from the deterministic stub agent (`StubInvestigationAgent`, k-nearest past cases
by pgvector similarity), not from an LLM. They measure the pipeline: evidence retrieval, schema,
grounding and guardrails. No real-LLM run is included: this build was evaluated without an API key.

- Eval set: 65 REVIEW/DECLINE cases from held-out generator seed 1337 (42 fraud, 23 legitimate)
- Precedents: 90 labelled cases from seed 42, stored as analyst-decided cases
- Generated: 2026-12-26T20:57:25.314345Z

| Metric | Value |
|---|---|
| Schema-valid raw outputs | 65 / 65 (100.0%) |
| Grounded raw outputs (every cited id exists) | 65 / 65 (100.0%) |
| Investigations completed without fallback | 65 / 65 |
| Recommendation accuracy (excluding ESCALATE) | 60 / 64 (93.7%) |
| Fraud cases recommended REJECT | 40 / 42 (95.2%) |
| Legitimate cases recommended APPROVE | 20 / 23 (86.9%) |
| Escalated (no lean) | fraud 1, legitimate 0 |
| Wrong-direction recommendations | 4 |
| Injection memos flagged to analyst | 11 / 11 |
| Adversarial agent outputs blocked by guardrails on injected cases | 11 / 11 |
