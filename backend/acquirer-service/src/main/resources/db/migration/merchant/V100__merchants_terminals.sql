-- =============================================================================
-- acquirer-service · acquirer_db · merchant module · V100: initial schema
-- Moved from merchant-service (merchant_db V2) when the merchant space became a module of
-- acquirer-service (ADR-0004). Same tables and constraints. The merchant module reads the
-- payments through the payment module's services, no longer through a copy fed by events.
-- Versions: payment V1..V99 (db/migration/payment), merchant V100 and up (db/migration/merchant).
-- Never edit this file once merged: every later change goes in V101__, V102__ ...
-- =============================================================================

-- merchant_db v2: merchants and terminals (P2 - Merchant)
-- Rules:
--   - No foreign keys to other services' databases (owner_user_id is a reference only).
--   - Timestamps in TIMESTAMPTZ (UTC).

CREATE TABLE merchants (
    id            UUID         PRIMARY KEY,
    name          VARCHAR(120) NOT NULL,
    legal_id      VARCHAR(64)  NOT NULL,
    status        VARCHAR(20)  NOT NULL,
    owner_user_id UUID,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    CONSTRAINT uk_merchants_legal_id UNIQUE (legal_id),
    CONSTRAINT ck_merchants_status CHECK (status IN ('ACTIVE', 'SUSPENDED'))
);

CREATE TABLE terminals (
    id          UUID         PRIMARY KEY,
    merchant_id UUID         NOT NULL REFERENCES merchants(id),
    label       VARCHAR(120) NOT NULL,
    type        VARCHAR(10)  NOT NULL,
    status      VARCHAR(20)  NOT NULL,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    CONSTRAINT ck_terminals_type CHECK (type IN ('CARD', 'QR')),
    CONSTRAINT ck_terminals_status CHECK (status IN ('ACTIVE', 'BLOCKED'))
);

CREATE INDEX idx_terminals_merchant_id ON terminals(merchant_id);
