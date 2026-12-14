package com.vaultbank.ledger;

/** Business event types. Adding one also needs a migration that updates ck_transactions_type. */
public enum TransactionType {
    DEPOSIT,
    WITHDRAWAL,
    TRANSFER,
    /** Savings to FD pool. */
    FD_OPEN,
    /** FD pool + interest to savings, on the maturity date. */
    FD_MATURITY_PAYOUT,
    /** FD pool + reduced interest to savings, before maturity. */
    FD_PREMATURE_CLOSURE,
    /** Interest capitalised into the FD pool when an FD auto-renews. */
    FD_RENEWAL,
    /** Loan receivable to the customer's account. */
    LOAN_DISBURSAL,
    /** Customer's account to loan receivable (principal), interest income and fee income. */
    LOAN_EMI
}
