-- =============================================================================
-- V6: credit bureau reports and loans (phase 5).
-- =============================================================================

ALTER TABLE transactions DROP CONSTRAINT ck_transactions_type;
ALTER TABLE transactions ADD CONSTRAINT ck_transactions_type CHECK (transaction_type IN (
    'DEPOSIT', 'WITHDRAWAL', 'TRANSFER',
    'FD_OPEN', 'FD_MATURITY_PAYOUT', 'FD_PREMATURE_CLOSURE', 'FD_RENEWAL',
    'LOAN_DISBURSAL', 'LOAN_EMI'));

-- Internal accounts for loans (balance = credits - debits, so an asset shows as negative):
--   INT-LOAN           loan receivable. Invariant: balance = -SUM(outstanding principal of running loans).
--   INT-LOAN-INTEREST  interest income, credited by the interest part of every EMI.
--   INT-LOAN-FEES      fee income (late fees), credited when a fee is actually collected.
INSERT INTO accounts (account_number, user_id, account_type) VALUES
    ('INT-LOAN', NULL, 'INTERNAL'),
    ('INT-LOAN-INTEREST', NULL, 'INTERNAL'),
    ('INT-LOAN-FEES', NULL, 'INTERNAL');

-- ---------------------------------------------------------------------------
-- Credit reports, one per PAN, as last received from the bureau. Keyed by PAN (not user):
-- a bureau knows people by PAN, and the score must survive even if the user row changes.
-- ---------------------------------------------------------------------------
CREATE TABLE credit_reports (
    id               BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    pan              VARCHAR(10)  NOT NULL,
    score            INT          NOT NULL,
    missed_payments  INT          NOT NULL DEFAULT 0,
    bureau           VARCHAR(30)  NOT NULL,
    version          BIGINT       NOT NULL DEFAULT 0,
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),

    CONSTRAINT uk_credit_reports_pan   UNIQUE (pan),
    CONSTRAINT ck_credit_reports_score CHECK (score BETWEEN 300 AND 900),
    CONSTRAINT ck_credit_reports_missed CHECK (missed_payments >= 0)
);

-- ---------------------------------------------------------------------------
-- Loan products: admin-editable base rate and limits per loan type.
-- ---------------------------------------------------------------------------
CREATE TABLE loan_products (
    id                 BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    loan_type          VARCHAR(20)   NOT NULL,
    base_rate          NUMERIC(5,2)  NOT NULL,
    min_amount         NUMERIC(19,2) NOT NULL,
    max_amount         NUMERIC(19,2) NOT NULL,
    min_tenure_months  INT           NOT NULL,
    max_tenure_months  INT           NOT NULL,
    updated_by         BIGINT        REFERENCES users (id),
    version            BIGINT        NOT NULL DEFAULT 0,
    created_at         TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at         TIMESTAMPTZ   NOT NULL DEFAULT now(),

    CONSTRAINT uk_loan_products_type   UNIQUE (loan_type),
    CONSTRAINT ck_loan_products_type   CHECK (loan_type IN ('PERSONAL', 'CAR', 'HOME')),
    CONSTRAINT ck_loan_products_rate   CHECK (base_rate > 0 AND base_rate < 30),
    CONSTRAINT ck_loan_products_amount CHECK (min_amount > 0 AND max_amount >= min_amount),
    CONSTRAINT ck_loan_products_tenure CHECK (min_tenure_months >= 1 AND max_tenure_months >= min_tenure_months)
);

INSERT INTO loan_products (loan_type, base_rate, min_amount, max_amount, min_tenure_months, max_tenure_months) VALUES
    ('PERSONAL', 11.00,  10000.00,  2500000.00,  6,  60),
    ('CAR',       9.00, 100000.00,  5000000.00, 12,  84),
    ('HOME',      8.50, 500000.00, 50000000.00, 60, 360);

CREATE SEQUENCE loan_number_seq AS BIGINT START WITH 1 INCREMENT BY 1 NO CYCLE;

-- ---------------------------------------------------------------------------
-- Loans. The offer (rate, EMI) is fixed when the application is decided;
-- the credit inputs are stored as they were, so every decision can be explained later.
-- ---------------------------------------------------------------------------
CREATE TABLE loans (
    id                       BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    loan_number              VARCHAR(20)   NOT NULL,
    user_id                  BIGINT        NOT NULL REFERENCES users (id),
    loan_type                VARCHAR(20)   NOT NULL,
    disbursement_account_id  BIGINT        NOT NULL REFERENCES accounts (id), -- receives the money, pays the EMIs
    principal                NUMERIC(19,2) NOT NULL,
    tenure_months            INT           NOT NULL,
    annual_rate              NUMERIC(5,2),             -- NULL only when rejected for credit score
    emi                      NUMERIC(19,2),
    credit_score             INT           NOT NULL,   -- as fetched at application time
    risk_band                VARCHAR(20)   NOT NULL,
    monthly_income           NUMERIC(19,2) NOT NULL,
    existing_emis            NUMERIC(19,2) NOT NULL,
    foir                     NUMERIC(7,4),
    status                   VARCHAR(20)   NOT NULL,
    decision_reason          VARCHAR(500),
    decided_by               BIGINT        REFERENCES users (id), -- NULL = decided automatically
    decided_at               TIMESTAMPTZ,
    review_remarks           VARCHAR(500),
    outstanding_principal    NUMERIC(19,2) NOT NULL DEFAULT 0,
    disbursed_on             DATE,
    closed_on                DATE,
    version                  BIGINT        NOT NULL DEFAULT 0,
    created_at               TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at               TIMESTAMPTZ   NOT NULL DEFAULT now(),

    CONSTRAINT uk_loans_number      UNIQUE (loan_number),
    CONSTRAINT ck_loans_type        CHECK (loan_type IN ('PERSONAL', 'CAR', 'HOME')),
    CONSTRAINT ck_loans_principal   CHECK (principal > 0),
    CONSTRAINT ck_loans_tenure      CHECK (tenure_months > 0),
    CONSTRAINT ck_loans_score       CHECK (credit_score BETWEEN 300 AND 900),
    CONSTRAINT ck_loans_band        CHECK (risk_band IN ('EXCELLENT', 'GOOD', 'FAIR', 'POOR')),
    CONSTRAINT ck_loans_status      CHECK (status IN ('APPLIED', 'UNDER_REVIEW', 'APPROVED', 'REJECTED',
                                                      'DISBURSED', 'OVERDUE', 'CLOSED')),
    CONSTRAINT ck_loans_outstanding CHECK (outstanding_principal >= 0 AND outstanding_principal <= principal),
    -- a loan that can still reach disbursal must carry a complete offer
    CONSTRAINT ck_loans_offer       CHECK (status = 'REJECTED' OR (annual_rate IS NOT NULL AND emi IS NOT NULL)),
    -- money is owed exactly while the loan is running
    CONSTRAINT ck_loans_running     CHECK (CASE WHEN status IN ('DISBURSED', 'OVERDUE')
                                                THEN outstanding_principal > 0
                                                ELSE outstanding_principal = 0 END)
);

CREATE INDEX idx_loans_user ON loans (user_id);
CREATE INDEX idx_loans_status ON loans (status);

-- ---------------------------------------------------------------------------
-- Amortization schedule, written once at disbursal. Paid rows record the journal that paid them.
-- ---------------------------------------------------------------------------
CREATE TABLE loan_installments (
    id                      BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    loan_id                 BIGINT        NOT NULL REFERENCES loans (id),
    installment_number      INT           NOT NULL,
    due_date                DATE          NOT NULL,
    emi_amount              NUMERIC(19,2) NOT NULL,
    principal_component     NUMERIC(19,2) NOT NULL,
    interest_component      NUMERIC(19,2) NOT NULL,
    closing_balance         NUMERIC(19,2) NOT NULL,
    status                  VARCHAR(20)   NOT NULL DEFAULT 'PENDING',
    late_fee                NUMERIC(19,2) NOT NULL DEFAULT 0,
    paid_on                 DATE,
    payment_transaction_id  BIGINT        REFERENCES transactions (id),
    version                 BIGINT        NOT NULL DEFAULT 0,
    created_at              TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at              TIMESTAMPTZ   NOT NULL DEFAULT now(),

    CONSTRAINT uk_installment_number   UNIQUE (loan_id, installment_number),
    CONSTRAINT ck_installment_status   CHECK (status IN ('PENDING', 'PAID', 'OVERDUE')),
    CONSTRAINT ck_installment_split    CHECK (emi_amount = principal_component + interest_component),
    CONSTRAINT ck_installment_amounts  CHECK (principal_component > 0 AND interest_component >= 0
                                              AND closing_balance >= 0 AND late_fee >= 0),
    CONSTRAINT ck_installment_paid     CHECK ((status = 'PAID') = (paid_on IS NOT NULL))
);

-- the EMI job's query: unpaid installments by due date (partial index skips the paid majority)
CREATE INDEX idx_installments_due ON loan_installments (due_date, loan_id) WHERE status <> 'PAID';
