package com.vaultbank.audit;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;

/**
 * One audit row. {@code @Immutable}: Hibernate never issues an UPDATE for it, and a DB trigger
 * rejects UPDATE/DELETE anyway. The actor is a plain id, not a User association, so writing an
 * audit row never loads (or locks) a user.
 */
@Getter
@Entity
@Immutable
@Table(name = "audit_logs")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AuditLog {

    static final int MAX_DETAILS = 1000;
    static final int MAX_USER_AGENT = 255;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "occurred_at", nullable = false)
    private Instant occurredAt;

    @Column(name = "actor_id")
    private Long actorId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 50)
    private AuditAction action;

    @Enumerated(EnumType.STRING)
    @Column(name = "entity_type", nullable = false, length = 30)
    private AuditEntityType entityType;

    @Column(name = "entity_id", length = 64)
    private String entityId;

    @Column(precision = 19, scale = 2)
    private BigDecimal amount;

    @Column(name = "ip_address", length = 45)
    private String ipAddress;

    @Column(name = "user_agent", length = MAX_USER_AGENT)
    private String userAgent;

    @Column(length = MAX_DETAILS)
    private String details;

    AuditLog(AuditEvent event, Instant occurredAt, String ipAddress, String userAgent) {
        this.occurredAt = occurredAt;
        this.actorId = event.actorId();
        this.action = event.action();
        this.entityType = event.entityType();
        this.entityId = event.entityId();
        this.amount = event.amount();
        this.ipAddress = ipAddress;
        this.userAgent = truncate(userAgent, MAX_USER_AGENT);
        this.details = truncate(event.details(), MAX_DETAILS);
    }

    private static String truncate(String value, int max) {
        return value == null || value.length() <= max ? value : value.substring(0, max);
    }
}
