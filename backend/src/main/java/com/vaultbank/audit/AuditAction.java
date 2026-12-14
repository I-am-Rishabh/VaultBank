package com.vaultbank.audit;

/** Every auditable business event. Stored as text, so adding one needs no migration. */
public enum AuditAction {
    // auth
    REGISTER, LOGIN, LOGIN_FAILED, LOGOUT, REFRESH_TOKEN_REUSE,
    // admin user management
    USER_DISABLED, USER_ENABLED,
    // accounts
    ACCOUNT_OPENED, ACCOUNT_FROZEN, ACCOUNT_UNFROZEN,
    // money movement
    DEPOSIT, WITHDRAWAL, TRANSFER, TRANSFER_HELD, TRANSFER_APPROVED, TRANSFER_REJECTED,
    // fixed deposits
    FD_OPENED, FD_PREMATURE_CLOSURE, FD_MATURED, FD_RENEWED, FD_RATE_CHANGED,
    // loans
    LOAN_APPLIED, LOAN_APPROVED, LOAN_REJECTED, LOAN_DISBURSED, EMI_PAID, EMI_MISSED, LOAN_CLOSED, LOAN_RATE_CHANGED,
    // operations
    JOB_RUN
}
