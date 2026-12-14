package com.vaultbank.fd;

public enum PayoutMode {
    /** At maturity, principal + interest go to the linked savings account. */
    PAYOUT,
    /** At maturity, principal + interest roll into a new FD of the same tenure at the then-current rate. */
    AUTO_RENEW
}
