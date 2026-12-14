package com.vaultbank.account;

public enum AccountType {
    SAVINGS,
    CURRENT,
    /** Bank-owned bookkeeping account (cash vault, suspense). Never visible to or targetable by customers. */
    INTERNAL
}
