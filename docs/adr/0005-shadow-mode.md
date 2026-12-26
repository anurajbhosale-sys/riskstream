# ADR 0005: Shadow mode for candidate rulesets

Status: accepted

## Context
Changing fraud rules is risky: a looser rule lets fraud through, a stricter one blocks good customers. We need
to see what a candidate would have done on real traffic before it decides anything.

## Decision
- Rulesets are immutable and versioned in Postgres (`rulesets`, `rules`). Status is one of DRAFT, SHADOW, ACTIVE
  or RETIRED. Partial unique indexes allow at most one ACTIVE and one SHADOW ruleset.
- For every transaction, risk-engine evaluates the live ruleset and, if one exists, the shadow ruleset on the
  **same feature vector**, so differences come from the rules alone.
- The shadow result goes to `shadow_decisions` together with the live outcome, in the same DB transaction as the
  live decision. It is never published and never affects the live outcome or score.
- `GET /api/shadow/report` returns the live-by-shadow outcome matrix, agreement rate, escalations (shadow
  stricter), relaxations, reason-code frequency for live versus shadow, and the latest 25 differences.
- `POST /api/rulesets/{v}/activate` promotes a version; the previous live one is retired. Each replica picks up
  changes within the 5 s refresh interval.

## Consequences
- Tested by `RulesetAndShadowIT`: a strict shadow ruleset sends a transaction to REVIEW in shadow, while the live
  decision and the published event stay APPROVE under v1; after activation the same pattern is decided REVIEW live.
- Offline, `RulesEvaluationTest` compares both seed rulesets on labelled synthetic data. The live shadow report
  has no labels, only disagreement, so it shows *impact*, not accuracy. Accuracy needs the analyst outcomes from
  case-service fed back, which is future work.
- Evaluating two rulesets roughly doubles rule CPU, which is negligible next to I/O.
