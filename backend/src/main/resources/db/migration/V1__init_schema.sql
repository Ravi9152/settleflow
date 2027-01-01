-- SettleFlow Core Schema (V1)
-- Design principles:
--   1. All monetary values stored as BIGINT paise (integer minor units) -> zero floating-point drift.
--   2. Wallet balance protected by CHECK (balance_paise >= 0), @Version (optimistic lock), and SELECT ... FOR UPDATE (pessimistic lock).
--   3. Idempotency enforced durably via UNIQUE constraint on wallet_transactions.idempotency_key.
--   4. Immutable double-entry ledger_entries provide complete auditability.

CREATE TABLE users (
    id              UUID PRIMARY KEY,
    name            VARCHAR(100) NOT NULL,
    email           VARCHAR(150) NOT NULL UNIQUE,
    password_hash   VARCHAR(255) NOT NULL,
    avatar_initials VARCHAR(4)   NOT NULL,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE TABLE wallet_accounts (
    id              UUID PRIMARY KEY,
    user_id         UUID         NOT NULL UNIQUE REFERENCES users(id),
    balance_paise   BIGINT       NOT NULL DEFAULT 0 CHECK (balance_paise >= 0),
    currency        VARCHAR(3)   NOT NULL DEFAULT 'INR',
    version         BIGINT       NOT NULL DEFAULT 0,
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE TABLE wallet_transactions (
    id                  UUID PRIMARY KEY,
    idempotency_key     VARCHAR(128) NOT NULL UNIQUE,
    request_hash        VARCHAR(64)  NOT NULL,
    tx_type             VARCHAR(24)  NOT NULL CHECK (tx_type IN ('TOP_UP', 'TRANSFER', 'SETTLEMENT')),
    from_wallet_id      UUID REFERENCES wallet_accounts(id),
    to_wallet_id        UUID REFERENCES wallet_accounts(id),
    amount_paise        BIGINT       NOT NULL CHECK (amount_paise > 0),
    status              VARCHAR(16)  NOT NULL CHECK (status IN ('COMPLETED', 'FAILED')),
    description         VARCHAR(255),
    response_json       TEXT,
    created_at          TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_wallet_tx_from ON wallet_transactions(from_wallet_id, created_at DESC);
CREATE INDEX idx_wallet_tx_to   ON wallet_transactions(to_wallet_id, created_at DESC);

CREATE TABLE ledger_entries (
    id                  UUID PRIMARY KEY,
    transaction_id      UUID        NOT NULL REFERENCES wallet_transactions(id),
    wallet_id           UUID        NOT NULL REFERENCES wallet_accounts(id),
    entry_type          VARCHAR(8)  NOT NULL CHECK (entry_type IN ('DEBIT', 'CREDIT')),
    amount_paise        BIGINT      NOT NULL CHECK (amount_paise > 0),
    balance_after_paise BIGINT      NOT NULL CHECK (balance_after_paise >= 0),
    counterparty_name   VARCHAR(100),
    description         VARCHAR(255),
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_ledger_wallet_created ON ledger_entries(wallet_id, created_at DESC);
CREATE INDEX idx_ledger_tx             ON ledger_entries(transaction_id);

CREATE TABLE expense_groups (
    id          UUID PRIMARY KEY,
    name        VARCHAR(120) NOT NULL,
    description VARCHAR(255),
    created_by  UUID         NOT NULL REFERENCES users(id),
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE TABLE group_members (
    group_id    UUID        NOT NULL REFERENCES expense_groups(id) ON DELETE CASCADE,
    user_id     UUID        NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    joined_at   TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (group_id, user_id)
);

CREATE TABLE expenses (
    id                  UUID PRIMARY KEY,
    group_id            UUID         NOT NULL REFERENCES expense_groups(id) ON DELETE CASCADE,
    paid_by_user_id     UUID         NOT NULL REFERENCES users(id),
    description         VARCHAR(200) NOT NULL,
    total_amount_paise  BIGINT       NOT NULL CHECK (total_amount_paise > 0),
    split_type          VARCHAR(16)  NOT NULL CHECK (split_type IN ('EQUAL', 'EXACT', 'PERCENTAGE')),
    created_at          TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_expenses_group_created ON expenses(group_id, created_at DESC);

CREATE TABLE expense_splits (
    id                  UUID PRIMARY KEY,
    expense_id          UUID        NOT NULL REFERENCES expenses(id) ON DELETE CASCADE,
    user_id             UUID        NOT NULL REFERENCES users(id),
    owed_amount_paise   BIGINT      NOT NULL CHECK (owed_amount_paise >= 0),
    percentage          NUMERIC(5,2),
    UNIQUE (expense_id, user_id)
);

CREATE INDEX idx_expense_splits_expense ON expense_splits(expense_id);
CREATE INDEX idx_expense_splits_user    ON expense_splits(user_id);

CREATE TABLE settlements (
    id                      UUID PRIMARY KEY,
    group_id                UUID        NOT NULL REFERENCES expense_groups(id) ON DELETE CASCADE,
    from_user_id            UUID        NOT NULL REFERENCES users(id),
    to_user_id              UUID        NOT NULL REFERENCES users(id),
    amount_paise            BIGINT      NOT NULL CHECK (amount_paise > 0),
    wallet_transaction_id   UUID        REFERENCES wallet_transactions(id),
    created_at              TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CHECK (from_user_id <> to_user_id)
);

CREATE INDEX idx_settlements_group_created ON settlements(group_id, created_at DESC);

CREATE TABLE notifications (
    id          UUID PRIMARY KEY,
    user_id     UUID         NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    event_type  VARCHAR(40)  NOT NULL,
    title       VARCHAR(140) NOT NULL,
    message     VARCHAR(400) NOT NULL,
    is_read     BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_notifications_user_created ON notifications(user_id, created_at DESC);
