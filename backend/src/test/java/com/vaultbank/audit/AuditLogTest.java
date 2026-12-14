package com.vaultbank.audit;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class AuditLogTest {

    private static final Instant NOW = Instant.parse("2026-07-01T05:00:00Z");

    @Test
    void eventIsCopiedFaithfully() {
        AuditEvent event = AuditEvent.of(AuditAction.TRANSFER, AuditEntityType.TRANSACTION, 42L)
                .by(7L).amount(new BigDecimal("150.00")).details("from A to B");
        AuditLog log = new AuditLog(event, NOW, "10.0.0.1", "curl/8");
        assertThat(log.getAction()).isEqualTo(AuditAction.TRANSFER);
        assertThat(log.getEntityType()).isEqualTo(AuditEntityType.TRANSACTION);
        assertThat(log.getEntityId()).isEqualTo("42");
        assertThat(log.getActorId()).isEqualTo(7L);
        assertThat(log.getAmount()).isEqualByComparingTo("150.00");
        assertThat(log.getDetails()).isEqualTo("from A to B");
        assertThat(log.getIpAddress()).isEqualTo("10.0.0.1");
        assertThat(log.getOccurredAt()).isEqualTo(NOW);
    }

    @Test
    void overlongTextIsTruncatedNotRejected() {
        // an audit write must never fail the business action because a reason was too long
        AuditEvent event = AuditEvent.of(AuditAction.LOGIN_FAILED, AuditEntityType.USER, null).details("x".repeat(5000));
        AuditLog log = new AuditLog(event, NOW, null, "a".repeat(600));
        assertThat(log.getDetails()).hasSize(AuditLog.MAX_DETAILS);
        assertThat(log.getUserAgent()).hasSize(AuditLog.MAX_USER_AGENT);
        assertThat(log.getEntityId()).isNull();
        assertThat(log.getActorId()).isNull();
    }

    @Test
    void witherMethodsDoNotMutateTheOriginal() {
        AuditEvent base = AuditEvent.of(AuditAction.DEPOSIT, AuditEntityType.TRANSACTION, "r1");
        AuditEvent withActor = base.by(1L);
        assertThat(base.actorId()).isNull();
        assertThat(withActor.actorId()).isEqualTo(1L);
    }
}
