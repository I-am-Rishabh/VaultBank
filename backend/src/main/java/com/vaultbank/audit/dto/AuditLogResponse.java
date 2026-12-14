package com.vaultbank.audit.dto;

import com.vaultbank.audit.AuditAction;
import com.vaultbank.audit.AuditEntityType;
import java.math.BigDecimal;
import java.time.Instant;

/** actorEmail is null for scheduled jobs and anonymous callers (e.g. a failed login). */
public record AuditLogResponse(
        Long id,
        Instant occurredAt,
        Long actorId,
        String actorEmail,
        AuditAction action,
        AuditEntityType entityType,
        String entityId,
        BigDecimal amount,
        String ipAddress,
        String userAgent,
        String details) {
}
