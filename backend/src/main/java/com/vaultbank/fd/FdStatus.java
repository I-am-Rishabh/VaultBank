package com.vaultbank.fd;

public enum FdStatus {
    ACTIVE,
    /** Paid out (principal + interest) to the linked savings account on maturity. */
    MATURED,
    /** Rolled over at maturity into a new FD (see renewed_from_id on the successor). */
    RENEWED,
    /** Closed early by the customer at a reduced rate. */
    PREMATURELY_CLOSED
}
