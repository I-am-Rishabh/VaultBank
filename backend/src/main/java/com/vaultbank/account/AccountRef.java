package com.vaultbank.account;

/**
 * A lightweight, <b>unlocked</b> view of an account's immutable facts (id, owner, type, number).
 * Reading these before taking row locks is safe because they never change. It lets a service
 * work out WHICH rows to lock (and in what order) without loading the Account entity early.
 * Loading it early would be a trap: a later SELECT ... FOR UPDATE returns the already-managed
 * entity with its stale balance.
 */
public record AccountRef(Long id, Long ownerId, AccountType type, String accountNumber) {

    public boolean isInternal() {
        return type == AccountType.INTERNAL;
    }

    public boolean isOwnedBy(Long userId) {
        return ownerId != null && ownerId.equals(userId);
    }
}
