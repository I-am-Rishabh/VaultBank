-- =============================================================================
-- V4: accounts, double-entry ledger, idempotency keys (phase 3).
--
-- Ledger model
--   transactions    = the business event (journal header): "deposit 500 into X"
--   ledger_entries  = its balanced legs: at least one DEBIT and one CREDIT, sums equal
--   accounts.balance = a cached running total, always equal to
--                      SUM(credits) - SUM(debits) of that account's entries
--
-- Money that enters or leaves the bank (cash deposits/withdrawals) and money "in flight"
-- (transfers held for review) is booked against INTERNAL accounts, so EVERY movement
-- is balanced and the sum of all account balances is always exactly zero.
-- =============================================================================

CREATE TABLE accounts (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    account_number  VARCHAR(20)   NOT NULL,
    user_id         BIGINT        REFERENCES users (id),
    account_type    VARCHAR(20)   NOT NULL,
    status          VARCHAR(20)   NOT NULL DEFAULT 'ACTIVE',
    balance         NUMERIC(19,2) NOT NULL DEFAULT 0,
    currency        VARCHAR(3)    NOT NULL DEFAULT 'INR',
    version         BIGINT        NOT NULL DEFAULT 0,
    created_at      TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ   NOT NULL DEFAULT now(),

    CONSTRAINT uk_accounts_number      UNIQUE (account_number),
    CONSTRAINT ck_accounts_type        CHECK (account_type IN ('SAVINGS', 'CURRENT', 'INTERNAL')),
    CONSTRAINT ck_accounts_status      CHECK (status IN ('ACTIVE', 'FROZEN', 'CLOSED')),
    -- customer accounts have an owner; internal bank accounts never do
    CONSTRAINT ck_accounts_owner       CHECK ((account_type = 'INTERNAL') = (user_id IS NULL)),
    -- last line of defence against overdraft, even if application checks are bypassed
    CONSTRAINT ck_accounts_no_overdraft CHECK (account_type = 'INTERNAL' OR balance >= 0)
);

CREATE INDEX idx_accounts_user ON accounts (user_id);

-- Internal accounts. Inserted first, so they get the lowest ids (relevant for lock ordering).
INSERT INTO accounts (account_number, user_id, account_type) VALUES
    ('INT-CASH', NULL, 'INTERNAL'),   -- cash vault: the other side of deposits and withdrawals
    ('INT-HOLD', NULL, 'INTERNAL');   -- suspense: funds of transfers held for admin review

CREATE TABLE transactions (
    id                      BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    reference               UUID          NOT NULL,
    transaction_type        VARCHAR(30)   NOT NULL,
    status                  VARCHAR(20)   NOT NULL,
    amount                  NUMERIC(19,2) NOT NULL,
    currency                VARCHAR(3)    NOT NULL DEFAULT 'INR',
    source_account_id       BIGINT        REFERENCES accounts (id),
    destination_account_id  BIGINT        REFERENCES accounts (id),
    initiated_by            BIGINT        REFERENCES users (id),   -- NULL for scheduled system jobs
    third_party             BOOLEAN       NOT NULL DEFAULT FALSE,  -- counts toward the daily limit
    flagged                 BOOLEAN       NOT NULL DEFAULT FALSE,  -- was held for admin review
    description             VARCHAR(140),
    reviewed_by             BIGINT        REFERENCES users (id),
    reviewed_at             TIMESTAMPTZ,
    review_remarks          VARCHAR(500),
    version                 BIGINT        NOT NULL DEFAULT 0,
    created_at              TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at              TIMESTAMPTZ   NOT NULL DEFAULT now(),

    CONSTRAINT uk_transactions_reference UNIQUE (reference),
    CONSTRAINT ck_transactions_type   CHECK (transaction_type IN ('DEPOSIT', 'WITHDRAWAL', 'TRANSFER')),
    CONSTRAINT ck_transactions_status CHECK (status IN ('COMPLETED', 'PENDING_REVIEW', 'REJECTED')),
    CONSTRAINT ck_transactions_amount CHECK (amount > 0)
);

-- daily-limit query: this user's transfers since midnight
CREATE INDEX idx_transactions_initiator_created ON transactions (initiated_by, created_at);
-- admin review queue: a partial index stays tiny because few rows are ever pending
CREATE INDEX idx_transactions_pending ON transactions (created_at) WHERE status = 'PENDING_REVIEW';

CREATE TABLE ledger_entries (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    transaction_id  BIGINT        NOT NULL REFERENCES transactions (id),
    account_id      BIGINT        NOT NULL REFERENCES accounts (id),
    direction       VARCHAR(6)    NOT NULL,
    amount          NUMERIC(19,2) NOT NULL,
    balance_after   NUMERIC(19,2) NOT NULL,   -- running balance: statements need no recomputation
    created_at      TIMESTAMPTZ   NOT NULL DEFAULT now(),

    CONSTRAINT ck_ledger_direction CHECK (direction IN ('DEBIT', 'CREDIT')),
    CONSTRAINT ck_ledger_amount    CHECK (amount > 0)
);

CREATE INDEX idx_ledger_account_created ON ledger_entries (account_id, created_at DESC, id DESC);
CREATE INDEX idx_ledger_transaction     ON ledger_entries (transaction_id);

-- ---------------------------------------------------------------------------
-- Guard 1: the ledger is append-only. Mistakes are fixed with a new reversing
-- entry, never by editing history; that is what makes it auditable.
-- ---------------------------------------------------------------------------
CREATE FUNCTION forbid_ledger_mutation() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'ledger_entries is append-only: % is not allowed', TG_OP;
END;
$$;

CREATE TRIGGER trg_ledger_entries_no_update_delete
    BEFORE UPDATE OR DELETE ON ledger_entries
    FOR EACH ROW EXECUTE FUNCTION forbid_ledger_mutation();

CREATE TRIGGER trg_ledger_entries_no_truncate
    BEFORE TRUNCATE ON ledger_entries
    FOR EACH STATEMENT EXECUTE FUNCTION forbid_ledger_mutation();

-- ---------------------------------------------------------------------------
-- Guard 2: every transaction's entries must balance (sum of debits = sum of credits).
-- A DEFERRED constraint trigger runs at COMMIT, after all legs are inserted, so the
-- database refuses to commit a half-written or unbalanced journal.
-- ---------------------------------------------------------------------------
CREATE FUNCTION check_transaction_balanced() RETURNS trigger
LANGUAGE plpgsql AS $$
DECLARE
    imbalance NUMERIC;
BEGIN
    SELECT COALESCE(SUM(CASE WHEN direction = 'DEBIT' THEN amount ELSE -amount END), 0)
      INTO imbalance
      FROM ledger_entries
     WHERE transaction_id = NEW.transaction_id;

    IF imbalance <> 0 THEN
        RAISE EXCEPTION 'Unbalanced ledger for transaction %: debits - credits = %', NEW.transaction_id, imbalance;
    END IF;
    RETURN NULL;
END;
$$;

CREATE CONSTRAINT TRIGGER trg_ledger_entries_balanced
    AFTER INSERT ON ledger_entries
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW EXECUTE FUNCTION check_transaction_balanced();

-- ---------------------------------------------------------------------------
-- Idempotency keys. The UNIQUE (user_id, idempotency_key) index is the concurrency
-- control: a duplicate request's INSERT ... ON CONFLICT waits for the first request's
-- transaction to finish, then sees its stored response.
-- ---------------------------------------------------------------------------
CREATE TABLE idempotency_keys (
    id               BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id          BIGINT       NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    idempotency_key  VARCHAR(64)  NOT NULL,
    operation        VARCHAR(40)  NOT NULL,
    request_hash     VARCHAR(64)  NOT NULL,
    response_body    TEXT,
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),

    CONSTRAINT uk_idempotency_user_key UNIQUE (user_id, idempotency_key)
);

CREATE INDEX idx_idempotency_created ON idempotency_keys (created_at);
