-- =============================================================================
-- V5: fixed deposits (phase 4).
-- =============================================================================

-- New journal types for FD money movements
ALTER TABLE transactions DROP CONSTRAINT ck_transactions_type;
ALTER TABLE transactions ADD CONSTRAINT ck_transactions_type CHECK (transaction_type IN (
    'DEPOSIT', 'WITHDRAWAL', 'TRANSFER',
    'FD_OPEN', 'FD_MATURITY_PAYOUT', 'FD_PREMATURE_CLOSURE', 'FD_RENEWAL'));

-- Internal accounts for FDs.
--   INT-FD           pool of FD principal the bank owes depositors.
--                    Invariant: its balance = SUM(principal) of ACTIVE fixed deposits.
--   INT-FD-INTEREST  interest expense: debited whenever FD interest is paid or capitalised.
INSERT INTO accounts (account_number, user_id, account_type) VALUES
    ('INT-FD', NULL, 'INTERNAL'),
    ('INT-FD-INTEREST', NULL, 'INTERNAL');

-- Admin-editable interest rates by tenure slab (inclusive month ranges).
CREATE TABLE fd_rate_slabs (
    id                 BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    min_tenure_months  INT          NOT NULL,
    max_tenure_months  INT          NOT NULL,
    annual_rate        NUMERIC(5,2) NOT NULL,
    updated_by         BIGINT       REFERENCES users (id),
    version            BIGINT       NOT NULL DEFAULT 0,
    created_at         TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at         TIMESTAMPTZ  NOT NULL DEFAULT now(),

    CONSTRAINT ck_fd_slab_range CHECK (min_tenure_months >= 1 AND max_tenure_months >= min_tenure_months),
    CONSTRAINT ck_fd_slab_rate  CHECK (annual_rate > 0 AND annual_rate < 20),
    -- No two slabs may cover the same month: a GiST exclusion constraint on integer ranges.
    -- A plain UNIQUE constraint cannot express "ranges must not overlap".
    CONSTRAINT ex_fd_slab_no_overlap EXCLUDE USING gist (
        int4range(min_tenure_months, max_tenure_months, '[]') WITH &&)
);

INSERT INTO fd_rate_slabs (min_tenure_months, max_tenure_months, annual_rate) VALUES
    (6, 11, 6.50),
    (12, 23, 7.00),
    (24, 35, 7.25),
    (36, 60, 7.50);

CREATE SEQUENCE fd_number_seq AS BIGINT START WITH 1 INCREMENT BY 1 NO CYCLE;

CREATE TABLE fixed_deposits (
    id                    BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    fd_number             VARCHAR(20)   NOT NULL,
    user_id               BIGINT        NOT NULL REFERENCES users (id),
    linked_account_id     BIGINT        NOT NULL REFERENCES accounts (id),  -- funded from / paid out to
    principal             NUMERIC(19,2) NOT NULL,
    annual_rate           NUMERIC(5,2)  NOT NULL,   -- locked at booking: later slab edits never change it
    senior_citizen_bonus  BOOLEAN       NOT NULL,
    tenure_months         INT           NOT NULL,
    payout_mode           VARCHAR(20)   NOT NULL,
    start_date            DATE          NOT NULL,
    maturity_date         DATE          NOT NULL,
    maturity_amount       NUMERIC(19,2) NOT NULL,
    status                VARCHAR(25)   NOT NULL,
    closed_on             DATE,
    interest_paid         NUMERIC(19,2),
    amount_paid           NUMERIC(19,2),
    renewed_from_id       BIGINT        REFERENCES fixed_deposits (id),
    version               BIGINT        NOT NULL DEFAULT 0,
    created_at            TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at            TIMESTAMPTZ   NOT NULL DEFAULT now(),

    CONSTRAINT uk_fd_number          UNIQUE (fd_number),
    CONSTRAINT ck_fd_principal       CHECK (principal > 0),
    CONSTRAINT ck_fd_maturity_amount CHECK (maturity_amount >= principal),
    CONSTRAINT ck_fd_tenure          CHECK (tenure_months BETWEEN 6 AND 60),
    CONSTRAINT ck_fd_dates           CHECK (maturity_date > start_date),
    CONSTRAINT ck_fd_payout_mode     CHECK (payout_mode IN ('PAYOUT', 'AUTO_RENEW')),
    CONSTRAINT ck_fd_status          CHECK (status IN ('ACTIVE', 'MATURED', 'RENEWED', 'PREMATURELY_CLOSED')),
    -- closed FDs must record when and how much; active ones must not
    CONSTRAINT ck_fd_closure CHECK ((status = 'ACTIVE') = (closed_on IS NULL))
);

CREATE INDEX idx_fd_user ON fixed_deposits (user_id);
-- the daily maturity job's query; partial, so it only indexes ACTIVE deposits
CREATE INDEX idx_fd_due ON fixed_deposits (maturity_date, id) WHERE status = 'ACTIVE';
