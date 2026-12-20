-- =============================================================================
-- acquirer-service · acquirer_db · merchant module · V102: refunds
-- MER-04. Merchant module is the only owner of refunds. refund_id is the idempotency key;
-- the same refund_id is reused on retries. Sum of REMBOURSEE refunds must not exceed the
-- captured amount of the payment.
-- =============================================================================

CREATE TABLE merchant_refunds (
    refund_id       UUID         PRIMARY KEY,
    transaction_id  UUID         NOT NULL,
    merchant_id     VARCHAR(64)  NOT NULL,
    amount_minor    BIGINT       NOT NULL,
    currency        VARCHAR(3)   NOT NULL,
    reason          VARCHAR(255),
    status          VARCHAR(20)  NOT NULL,
    refusal_code    VARCHAR(40),
    requested_at    TIMESTAMPTZ  NOT NULL,
    responded_at    TIMESTAMPTZ,
    created_at      TIMESTAMPTZ  NOT NULL,
    updated_at      TIMESTAMPTZ  NOT NULL,
    CONSTRAINT ck_merchant_refunds_amount_positive CHECK (amount_minor > 0),
    CONSTRAINT ck_merchant_refunds_status CHECK (status IN ('PENDING', 'REMBOURSEE', 'REFUSEE'))
);

CREATE INDEX idx_merchant_refunds_transaction ON merchant_refunds (transaction_id);
CREATE INDEX idx_merchant_refunds_merchant ON merchant_refunds (merchant_id, created_at DESC);
