package com.vaultbank.ledger;

/**
 * Balances are stored as CREDIT minus DEBIT, so a CREDIT increases a customer account
 * (the bank owes the customer more). Internal accounts such as the cash vault therefore show
 * negative balances: that is their debit balance. The sum of ALL balances is always zero.
 */
public enum EntryDirection {
    DEBIT,
    CREDIT
}
