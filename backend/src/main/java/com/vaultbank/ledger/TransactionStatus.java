package com.vaultbank.ledger;

public enum TransactionStatus {
    COMPLETED,
    /** High-value transfer: funds debited and parked in the suspense account until an admin decides. */
    PENDING_REVIEW,
    /** Review rejected: the held funds were returned to the source account. */
    REJECTED
}
