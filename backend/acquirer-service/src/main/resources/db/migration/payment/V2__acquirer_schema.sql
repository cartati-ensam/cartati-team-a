-- acquirer_db v2 schema (P1 - Acquirer Core)
-- Rules:
--   - Amounts in BIGINT cents (never FLOAT/DOUBLE).
--   - No foreign keys to other services' databases (merchant_id, terminal_id are IDs only).
--   - Never store full PAN, CVV, or OTP (card_bin + pan_masked only).
--   - refunded_amount_cents removed in v2 (refunds owned by merchant-service).
--   - Timestamps in TIMESTAMPTZ (UTC).

CREATE TABLE payments (
    transaction_id        UUID         PRIMARY KEY,
    idempotency_key       VARCHAR(128) NOT NULL UNIQUE,
    merchant_id           UUID         NOT NULL,
    terminal_id           UUID,
    amount_cents          BIGINT       NOT NULL CHECK (amount_cents > 0),
    captured_amount_cents BIGINT       NOT NULL DEFAULT 0 CHECK (captured_amount_cents >= 0),
    card_bin              VARCHAR(6)   NOT NULL,
    pan_masked            VARCHAR(19)  NOT NULL,
    status                VARCHAR(20)  NOT NULL,
    refusal_code          VARCHAR(40),
    version               BIGINT       NOT NULL DEFAULT 0,
    created_at            TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at            TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE INDEX idx_payments_merchant_created
    ON payments (merchant_id, created_at DESC);

CREATE TABLE payment_status_history (
    id             UUID         PRIMARY KEY,
    transaction_id UUID         NOT NULL REFERENCES payments (transaction_id),
    from_status    VARCHAR(20),
    to_status      VARCHAR(20)  NOT NULL,
    reason         VARCHAR(255),
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE INDEX idx_payment_status_history_tx
    ON payment_status_history (transaction_id, created_at);

CREATE TABLE outbox_events (
    id           UUID         PRIMARY KEY,
    aggregate_id UUID         NOT NULL,
    event_type   VARCHAR(100) NOT NULL,
    payload      JSONB        NOT NULL,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    published_at TIMESTAMPTZ
);

CREATE INDEX idx_outbox_events_unpublished
    ON outbox_events (created_at)
    WHERE published_at IS NULL;
