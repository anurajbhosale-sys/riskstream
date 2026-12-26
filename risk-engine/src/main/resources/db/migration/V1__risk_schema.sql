-- Versioned rulesets. A ruleset version is immutable once created; changes create a new version.
CREATE TABLE rulesets (
    version                       INT PRIMARY KEY,
    name                          TEXT        NOT NULL,
    status                        TEXT        NOT NULL CHECK (status IN ('DRAFT', 'ACTIVE', 'SHADOW', 'RETIRED')),
    review_threshold              INT         NOT NULL,
    decline_threshold             INT         NOT NULL,
    degraded_review_amount_minor  BIGINT      NOT NULL,
    created_at                    TIMESTAMPTZ NOT NULL DEFAULT now(),
    created_by                    TEXT        NOT NULL,
    status_changed_at             TIMESTAMPTZ NOT NULL DEFAULT now(),
    notes                         TEXT
);
-- At most one live and one shadow ruleset.
CREATE UNIQUE INDEX uq_rulesets_one_active ON rulesets ((status)) WHERE status = 'ACTIVE';
CREATE UNIQUE INDEX uq_rulesets_one_shadow ON rulesets ((status)) WHERE status = 'SHADOW';

CREATE TABLE rules (
    ruleset_version INT  NOT NULL REFERENCES rulesets (version),
    position        INT  NOT NULL,
    code            TEXT NOT NULL,
    type            TEXT NOT NULL,
    weight          INT  NOT NULL CHECK (weight BETWEEN 0 AND 100),
    params          JSONB NOT NULL,
    PRIMARY KEY (ruleset_version, code)
);

-- One live decision per transaction: the primary key is what makes the consumer idempotent.
CREATE TABLE decisions (
    transaction_id    UUID PRIMARY KEY,
    event_id          UUID        NOT NULL,
    account_id        TEXT        NOT NULL,
    outcome           TEXT        NOT NULL,
    score             INT         NOT NULL,
    reason_codes      TEXT[]      NOT NULL,
    triggered_rules   JSONB       NOT NULL,
    ruleset_version   INT         NOT NULL,
    features          JSONB       NOT NULL,
    degraded          BOOLEAN     NOT NULL,
    amount_minor      BIGINT      NOT NULL,
    currency          CHAR(3)     NOT NULL,
    merchant_name     TEXT,
    merchant_category CHAR(4)     NOT NULL,
    country           CHAR(2)     NOT NULL,
    occurred_at       TIMESTAMPTZ NOT NULL,
    received_at       TIMESTAMPTZ NOT NULL,
    decided_at        TIMESTAMPTZ NOT NULL
);
CREATE INDEX ix_decisions_decided_at ON decisions (decided_at DESC);
CREATE INDEX ix_decisions_account ON decisions (account_id, occurred_at DESC);

-- Candidate ruleset results. Never published, never affect the live outcome.
CREATE TABLE shadow_decisions (
    transaction_id  UUID        NOT NULL,
    ruleset_version INT         NOT NULL,
    outcome         TEXT        NOT NULL,
    score           INT         NOT NULL,
    reason_codes    TEXT[]      NOT NULL,
    live_version    INT         NOT NULL,
    live_outcome    TEXT        NOT NULL,
    live_score      INT         NOT NULL,
    decided_at      TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (transaction_id, ruleset_version)
);
CREATE INDEX ix_shadow_version_time ON shadow_decisions (ruleset_version, decided_at DESC);

-- Copy of every record that reached the dead-letter topic, for inspection and replay.
CREATE TABLE dead_letters (
    id              BIGSERIAL PRIMARY KEY,
    dlt_partition   INT         NOT NULL,
    dlt_offset      BIGINT      NOT NULL,
    original_topic  TEXT        NOT NULL,
    original_partition INT,
    original_offset BIGINT,
    msg_key         TEXT,
    payload         TEXT,
    exception_class TEXT,
    exception_message TEXT,
    received_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    replayed_at     TIMESTAMPTZ,
    replay_count    INT         NOT NULL DEFAULT 0,
    UNIQUE (dlt_partition, dlt_offset)
);

CREATE TABLE outbox (
    id           UUID PRIMARY KEY,
    seq          BIGSERIAL   NOT NULL UNIQUE,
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
