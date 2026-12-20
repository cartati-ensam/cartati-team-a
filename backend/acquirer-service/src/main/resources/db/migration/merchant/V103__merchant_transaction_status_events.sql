-- =============================================================================
-- acquirer-service · acquirer_db · merchant module · V103: status history
-- MER-03 timeline + MER-05/MER-06 local-day aggregates. Every accepted
-- transaction.status.changed event is copied here in the same DB transaction
-- as the projection update. The merchant module never reads payment tables.
-- =============================================================================

CREATE TABLE merchant_transaction_status_events (
    event_id                UUID        PRIMARY KEY,
    transaction_id          UUID        NOT NULL,
    merchant_id             VARCHAR(64) NOT NULL,
    sequence                BIGINT      NOT NULL,
    status                  VARCHAR(20) NOT NULL,
    previous_status         VARCHAR(20),
    refusal_code            VARCHAR(40),
    authorization_code      VARCHAR(64),
    captured_amount_minor   BIGINT      NOT NULL DEFAULT 0,
    occurred_at             TIMESTAMPTZ NOT NULL,
    CONSTRAINT ck_merchant_status_events_status
        CHECK (status IN ('EN_ATTENTE', 'OTP_REQUIRED', 'AUTORISEE', 'REFUSEE',
                          'ANNULEE', 'CAPTUREE', 'REMBOURSEE'))
);

CREATE INDEX idx_merchant_status_events_transaction
    ON merchant_transaction_status_events (transaction_id, sequence);
CREATE INDEX idx_merchant_status_events_merchant_day
    ON merchant_transaction_status_events (merchant_id, status, occurred_at DESC);
