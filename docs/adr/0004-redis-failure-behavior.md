# ADR 0004: Explicit behaviour when Redis is unavailable

Status: accepted

## Context
Behavioural features (velocity, amount deviation, new or recent device, impossible travel) live in Redis. Redis
can be slow, restarting, or partitioned away. Blocking the consumer stops all scoring; failing every record sends
the whole stream to the DLT. Neither is acceptable for payments.

## Decision
Fail open on features, but not blindly:
1. Lettuce runs with a 250 ms command timeout and `REJECT_COMMANDS` while disconnected, so failures surface fast
   instead of queueing.
2. All Redis access goes through the Resilience4j circuit breaker `redis` (opens at 50% failures over 20 calls,
   probes again after 5 s). While it is open, Redis is not called at all.
3. On any Redis failure the transaction is scored with `FeatureVector.unavailable()`. The rule engine then:
   - skips rules that need history;
   - still runs stateless rules (amount threshold, merchant category), so obvious risk can still be declined;
   - always adds reason code `FEATURES_UNAVAILABLE` and marks the decision `degraded=true`;
   - sends amounts at or above the ruleset's `degradedReviewAmountMinor` (500.00 in the seed rulesets) to at least
     REVIEW, with reason `DEGRADED_AMOUNT_REVIEW`.
4. The Redis health indicator is disabled for readiness: losing Redis degrades scoring but must not pull every
   risk-engine pod out of rotation.
5. Metric `riskstream.features.unavailable` counts degraded scorings, for alerting.

## Consequences
- Tested in `RuleEngineTest` (degraded unit cases) and `RedisFeatureStoreIT.redisOutageProducesDegradedDecisionsAndRecovers`,
  which pauses the real Redis container: small amounts are approved with `FEATURES_UNAVAILABLE`, a 750.00 payment
  goes to REVIEW, and once Redis returns and the breaker half-opens, decisions use features again.
- Transactions scored while Redis was down are not added to the history, so features are slightly under-counted
  for a while after an outage. Rebuilding history from `decisions` is possible but not implemented.
- The degraded threshold is part of the versioned ruleset, so risk teams can tune fail-open versus fail-closed
  without a deploy.
