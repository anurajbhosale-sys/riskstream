CREATE TABLE transactions (
    id                UUID PRIMARY KEY,
    client_id         TEXT        NOT NULL,
    idempotency_key   TEXT        NOT NULL,
    request_hash      CHAR(64)    NOT NULL,
    account_id        TEXT        NOT NULL,
    amount_minor      BIGINT      NOT NULL CHECK (amount_minor > 0),
    currency          CHAR(3)     NOT NULL,
    merchant_id       TEXT        NOT NULL,
    merchant_name     TEXT,
    merchant_category CHAR(4)     NOT NULL,
    country           CHAR(2)     NOT NULL,
    device_id         TEXT        NOT NULL,
    latitude          DOUBLE PRECISION NOT NULL,
    longitude         DOUBLE PRECISION NOT NULL,
    description       TEXT,
    occurred_at       TIMESTAMPTZ NOT NULL,
    received_at       TIMESTAMPTZ NOT NULL,
    -- Idempotency keys are scoped to the authenticated client (JWT subject).
    CONSTRAINT uq_transactions_idempotency UNIQUE (client_id, idempotency_key)
);

CREATE INDEX ix_transactions_account_time ON transactions (account_id, occurred_at DESC);

-- Transactional outbox: written in the same database transaction as the business row,
-- published to Kafka asynchronously by OutboxRelay.
CREATE TABLE outbox (
    id           UUID PRIMARY KEY,           -- doubles as the event id
    seq          BIGSERIAL   NOT NULL UNIQUE, -- publish order
    aggregate_id UUID        NOT NULL,
    topic        TEXT        NOT NULL,
    msg_key      TEXT        NOT NULL,
    event_type   TEXT        NOT NULL,
    payload      TEXT        NOT NULL,
    headers      JSONB       NOT NULL DEFAULT '{}'::jsonb,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    published_at TIMESTAMPTZ,
    attempts     INT         NOT NULL DEFAULT 0,
    last_error   TEXT
);

CREATE INDEX ix_outbox_unpublished ON outbox (seq) WHERE published_at IS NULL;
CREATE INDEX ix_outbox_published_at ON outbox (published_at) WHERE published_at IS NOT NULL;
