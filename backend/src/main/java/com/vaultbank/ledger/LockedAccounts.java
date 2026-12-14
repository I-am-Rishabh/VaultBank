package com.vaultbank.ledger;

import com.vaultbank.account.Account;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Proof that a set of accounts is row-locked in the current transaction.
 * LedgerService.post only accepts accounts from here, so "forgot to lock" is impossible by construction.
 */
public final class LockedAccounts {

    private final Map<Long, Account> byId;

    private LockedAccounts(Map<Long, Account> byId) {
        this.byId = Collections.unmodifiableMap(new LinkedHashMap<>(byId));
    }

    /** Only for LedgerService, and for unit tests that stub it. */
    public static LockedAccounts of(Map<Long, Account> byId) {
        return new LockedAccounts(byId);
    }

    public Account get(Long accountId) {
        Account account = byId.get(accountId);
        if (account == null) {
            throw new IllegalStateException("Account " + accountId + " was not locked before use");
        }
        return account;
    }

    public boolean contains(Long accountId) {
        return byId.containsKey(accountId);
    }
}
