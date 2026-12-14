package com.vaultbank.account;

public enum AccountStatus {
    /** Normal operation. */
    ACTIVE,
    /** Blocked by an admin: no customer-initiated debits or credits. */
    FROZEN,
    /** Permanently closed. */
    CLOSED
}
