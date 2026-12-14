package com.vaultbank.credit;

import com.vaultbank.common.entity.AuditableEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** The last report received for a PAN. Written by the mock bureau with atomic SQL; read as {@link CreditScore}. */
@Getter
@Entity
@Table(name = "credit_reports")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class CreditReport extends AuditableEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, updatable = false, length = 10)
    private String pan;

    @Column(nullable = false)
    private int score;

    @Column(name = "missed_payments", nullable = false)
    private int missedPayments;

    @Column(nullable = false, length = 30)
    private String bureau;

    @Version
    private long version;
}
