-- =============================================================================
-- acquirer-service · acquirer_db · merchant module · V101: transaction projection
-- CFL-105 / MER-02. Fed by transaction.status.changed (queue
-- acquirer-service.transaction.status.changed); the merchant module never reads
-- the payment module's tables. V100 is frozen: every later change goes here.
-- =============================================================================

CREATE TABLE merchant_transactions (
    transaction_id          UUID         PRIMARY KEY,
    transaction_id_text     VARCHAR(36)  NOT NULL,
    merchant_id             VARCHAR(64)  NOT NULL,
    terminal_id             VARCHAR(64),
    reference               VARCHAR(16)  NOT NULL,
    created_at              TIMESTAMPTZ  NOT NULL,
    updated_at              TIMESTAMPTZ  NOT NULL,
    status                  VARCHAR(20)  NOT NULL,
    previous_status         VARCHAR(20),
    refusal_code            VARCHAR(40),
    authorization_code      VARCHAR(64),
    amount_minor            BIGINT       NOT NULL,
    captured_amount_minor   BIGINT       NOT NULL,
    currency                VARCHAR(3)   NOT NULL,
    masked_pan              VARCHAR(64)  NOT NULL,
    channel                 VARCHAR(16)  NOT NULL,
    terminal_label          VARCHAR(120),
    sequence                BIGINT       NOT NULL,
    CONSTRAINT ck_merchant_transactions_channel
        CHECK (channel IN ('ECOMMERCE', 'TERMINAL', 'WALLET_QR'))
);

CREATE INDEX idx_merchant_transactions_merchant_created
    ON merchant_transactions (merchant_id, created_at DESC);
CREATE INDEX idx_merchant_transactions_merchant_status
    ON merchant_transactions (merchant_id, status, created_at DESC);
CREATE INDEX idx_merchant_transactions_reference
    ON merchant_transactions (merchant_id, reference);

-- eventId is stored in the same DB transaction as the projection change.
-- A RabbitMQ redelivery is therefore a no-op.
CREATE TABLE processed_events (
    event_id      UUID         PRIMARY KEY,
    event_type    VARCHAR(80)  NOT NULL,
    processed_at  TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);
