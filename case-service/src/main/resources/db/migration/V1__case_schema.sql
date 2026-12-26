CREATE EXTENSION IF NOT EXISTS vector;

CREATE TABLE users (
    username      TEXT PRIMARY KEY,
    password_hash TEXT    NOT NULL,
    roles         TEXT[]  NOT NULL,
    enabled       BOOLEAN NOT NULL DEFAULT true
);

-- Read model of every decided transaction (from decisions.v1), used by the agent's history tool.
CREATE TABLE account_transactions (
    transaction_id    UUID PRIMARY KEY,
    account_id        TEXT        NOT NULL,
    amount_minor      BIGINT      NOT NULL,
    currency          CHAR(3)     NOT NULL,
    merchant_name     TEXT,
    merchant_category CHAR(4)     NOT NULL,
    country           CHAR(2)     NOT NULL,
    device_id         TEXT        NOT NULL,
    description       TEXT,
    occurred_at       TIMESTAMPTZ NOT NULL,
    outcome           TEXT        NOT NULL,
    score             INT         NOT NULL
);
CREATE INDEX ix_account_tx_account_time ON account_transactions (account_id, occurred_at DESC);

CREATE TABLE cases (
    id                UUID PRIMARY KEY,
    transaction_id    UUID        NOT NULL UNIQUE,  -- one case per transaction: idempotent consumer
    account_id        TEXT        NOT NULL,
    outcome           TEXT        NOT NULL,          -- risk-engine decision that opened the case
    score             INT         NOT NULL,
    reason_codes      TEXT[]      NOT NULL,
    triggered_rules   JSONB       NOT NULL,
    features          JSONB       NOT NULL,
    ruleset_version   INT         NOT NULL,
    degraded          BOOLEAN     NOT NULL,
    amount_minor      BIGINT      NOT NULL,
    currency          CHAR(3)     NOT NULL,
    merchant_name     TEXT,
    merchant_category CHAR(4)     NOT NULL,
    country           CHAR(2)     NOT NULL,
    device_id         TEXT        NOT NULL,
    description       TEXT,
    occurred_at       TIMESTAMPTZ NOT NULL,
    opened_at         TIMESTAMPTZ NOT NULL,
    status            TEXT        NOT NULL CHECK (status IN ('OPEN', 'INVESTIGATING', 'AWAITING_REVIEW', 'APPROVED', 'REJECTED')),
    status_changed_at TIMESTAMPTZ NOT NULL,
    decided_by        TEXT,
    decided_at        TIMESTAMPTZ,
    decision_note     TEXT,
    embedding         vector(32)  NOT NULL
);
CREATE INDEX ix_cases_status_opened ON cases (status, opened_at DESC);
CREATE INDEX ix_cases_embedding ON cases USING hnsw (embedding vector_cosine_ops);

CREATE TABLE investigations (
    id                  UUID PRIMARY KEY,
    case_id             UUID        NOT NULL REFERENCES cases (id),
    provider            TEXT        NOT NULL,   -- stub | openai | anthropic
    model               TEXT,
    status              TEXT        NOT NULL CHECK (status IN ('COMPLETED', 'FALLBACK')),
    summary             TEXT        NOT NULL,
    recommendation      TEXT        NOT NULL CHECK (recommendation IN ('APPROVE', 'REJECT', 'ESCALATE')),
    confidence          DOUBLE PRECISION NOT NULL CHECK (confidence BETWEEN 0 AND 1),
    evidence_ids        TEXT[]      NOT NULL,
    evidence_pack       JSONB       NOT NULL,   -- exactly what the agent was shown
    fallback_reason     TEXT,
    injection_suspected BOOLEAN     NOT NULL,
    raw_output          TEXT,
    latency_ms          BIGINT      NOT NULL,
    created_at          TIMESTAMPTZ NOT NULL
);
CREATE INDEX ix_investigations_case ON investigations (case_id, created_at DESC);

-- Append-only, hash-chained audit log.
CREATE TABLE audit_log (
    id        BIGSERIAL PRIMARY KEY,
    at_micros BIGINT      NOT NULL,
    actor     TEXT        NOT NULL,
    action    TEXT        NOT NULL,
    case_id   UUID,
    details   TEXT        NOT NULL,  -- JSON, stored as text so the hash input is byte-exact
    prev_hash CHAR(64)    NOT NULL,
    hash      CHAR(64)    NOT NULL UNIQUE
);
CREATE INDEX ix_audit_case ON audit_log (case_id, id);

CREATE FUNCTION audit_log_is_append_only() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'audit_log is append-only (% blocked)', TG_OP;
END
$$;
CREATE TRIGGER audit_log_no_update_delete BEFORE UPDATE OR DELETE ON audit_log
    FOR EACH ROW EXECUTE FUNCTION audit_log_is_append_only();
CREATE TRIGGER audit_log_no_truncate BEFORE TRUNCATE ON audit_log
    FOR EACH STATEMENT EXECUTE FUNCTION audit_log_is_append_only();
