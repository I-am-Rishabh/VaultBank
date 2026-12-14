package com.vaultbank.transaction;

import com.vaultbank.ledger.LedgerEntry;
import com.vaultbank.ledger.TransactionType;
import java.time.Instant;
import org.springframework.data.jpa.domain.Specification;

/**
 * Composable filters for statement queries. Specifications only add a WHERE clause for the
 * filters actually supplied. The alternative, "(:param IS NULL OR col = :param)", trips over
 * PostgreSQL parameter type inference and defeats index use.
 */
final class LedgerEntrySpecifications {

    private LedgerEntrySpecifications() {
    }

    static Specification<LedgerEntry> ownedBy(Long userId) {
        return (root, query, cb) -> cb.equal(root.get("account").get("user").get("id"), userId);
    }

    static Specification<LedgerEntry> forAccount(Long accountId) {
        return (root, query, cb) -> cb.equal(root.get("account").get("id"), accountId);
    }

    static Specification<LedgerEntry> ofType(TransactionType type) {
        return (root, query, cb) -> cb.equal(root.get("transaction").get("type"), type);
    }

    static Specification<LedgerEntry> createdFrom(Instant inclusive) {
        return (root, query, cb) -> cb.greaterThanOrEqualTo(root.get("createdAt"), inclusive);
    }

    static Specification<LedgerEntry> createdBefore(Instant exclusive) {
        return (root, query, cb) -> cb.lessThan(root.get("createdAt"), exclusive);
    }
}
