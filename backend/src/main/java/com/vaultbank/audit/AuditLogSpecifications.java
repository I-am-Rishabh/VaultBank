package com.vaultbank.audit;

import java.time.Instant;
import org.springframework.data.jpa.domain.Specification;

/** Composable filters; the service adds only those the admin actually supplied (as in LedgerEntrySpecifications). */
final class AuditLogSpecifications {

    private AuditLogSpecifications() {
    }

    static Specification<AuditLog> any() {
        return (root, query, cb) -> cb.conjunction();
    }

    static Specification<AuditLog> actor(Long actorId) {
        return (root, query, cb) -> cb.equal(root.get("actorId"), actorId);
    }

    static Specification<AuditLog> action(AuditAction action) {
        return (root, query, cb) -> cb.equal(root.get("action"), action);
    }

    static Specification<AuditLog> entityType(AuditEntityType type) {
        return (root, query, cb) -> cb.equal(root.get("entityType"), type);
    }

    static Specification<AuditLog> entityId(String entityId) {
        return (root, query, cb) -> cb.equal(root.get("entityId"), entityId);
    }

    static Specification<AuditLog> occurredFrom(Instant inclusive) {
        return (root, query, cb) -> cb.greaterThanOrEqualTo(root.get("occurredAt"), inclusive);
    }

    static Specification<AuditLog> occurredBefore(Instant exclusive) {
        return (root, query, cb) -> cb.lessThan(root.get("occurredAt"), exclusive);
    }
}
