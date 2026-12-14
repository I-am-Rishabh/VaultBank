package com.vaultbank.audit;

import java.math.BigDecimal;

/**
 * What a service reports. Built fluently so call sites read like a sentence:
 * {@code AuditEvent.of(TRANSFER, TRANSACTION, ref).by(userId).amount(amount).details("to 1000...")}.
 * The IP address and user agent are NOT passed in: the audit service takes them from the current request.
 */
public record AuditEvent(AuditAction action, AuditEntityType entityType, String entityId, Long actorId,
                         BigDecimal amount, String details) {

    public static AuditEvent of(AuditAction action, AuditEntityType entityType, Object entityId) {
        return new AuditEvent(action, entityType, entityId == null ? null : entityId.toString(), null, null, null);
    }

    public AuditEvent by(Long actorId) {
        return new AuditEvent(action, entityType, entityId, actorId, amount, details);
    }

    public AuditEvent amount(BigDecimal amount) {
        return new AuditEvent(action, entityType, entityId, actorId, amount, details);
    }

    public AuditEvent details(String details) {
        return new AuditEvent(action, entityType, entityId, actorId, amount, details);
    }
}
