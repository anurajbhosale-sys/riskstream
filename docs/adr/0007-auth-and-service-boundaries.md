# ADR 0007: Authentication, roles and service boundaries

Status: accepted

## Context
Three services, one analyst UI, one machine client (the payment gateway / simulator / load generator). The brief
asks for Spring Security with JWT and the roles ANALYST and ADMIN, and for at most three deployable services.

## Decision
- case-service issues HS256 JWTs at `POST /api/auth/token` (BCrypt user store, three demo users seeded only into an
  empty database, passwords from environment). Every service validates tokens locally with the shared secret
  (`RISKSTREAM_JWT_SECRET`, at least 32 bytes) as an OAuth2 resource server. No session state anywhere.
- Roles in the `roles` claim: `ANALYST` (read decisions and cases, decide cases), `ADMIN` (also manage rulesets,
  shadow mode, dead-letter replay, audit log, re-investigation), `SERVICE` (submit transactions; cannot read
  cases). The admin demo user has ADMIN and ANALYST.
- Idempotency keys are scoped to the token subject, so two clients cannot collide.
- Login failures run a BCrypt comparison against a dummy hash, so response time does not reveal whether a user
  exists; logins and failures go to the audit log (service logins excluded to keep it readable).
- Database per service (txdb, riskdb, casedb on one Postgres instance locally). Services share only Kafka topics
  and the event-contracts module. case-service keeps its own read model of account history from `decisions.v1`
  instead of calling transaction-service, so investigations have no runtime dependency on it.
- The dashboard polls REST endpoints every 2-5 s through an nginx same-origin proxy. Polling the database works
  across any number of risk-engine replicas, unlike an in-memory SSE broadcast, and avoids CORS.

## Consequences
- HS256 means every service holds the signing secret. With more services or third-party verifiers, switch to
  RS256/ES256 with a JWKS endpoint (or a real IdP) so only the issuer holds a private key.
- There is no refresh token or revocation list; tokens live 8 h. Fine for a demo, not for production.
- No login rate limiting is implemented.
