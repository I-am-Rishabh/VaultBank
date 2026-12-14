package com.vaultbank.ledger;

/** Internal bank accounts seeded by migrations, identified by their fixed account numbers. */
public enum SystemAccount {
    /** Cash vault: counter-account of customer deposits and withdrawals. */
    CASH("INT-CASH"),
    /** Suspense account: holds funds of high-value transfers awaiting admin review. */
    TRANSFER_HOLD("INT-HOLD"),
    /** Pool of fixed-deposit principal. Balance = sum of ACTIVE FD principals. */
    FD_POOL("INT-FD"),
    /** Interest expense on fixed deposits. */
    FD_INTEREST_EXPENSE("INT-FD-INTEREST"),
    /** Loan receivable (an asset, so its balance is negative). Balance = -(outstanding principal of running loans). */
    LOAN_RECEIVABLE("INT-LOAN"),
    /** Interest income from loan EMIs. */
    LOAN_INTEREST_INCOME("INT-LOAN-INTEREST"),
    /** Late-fee income, recognised when the fee is collected. */
    LOAN_FEE_INCOME("INT-LOAN-FEES");

    private final String accountNumber;

    SystemAccount(String accountNumber) {
        this.accountNumber = accountNumber;
    }

    public String accountNumber() {
        return accountNumber;
    }
}
