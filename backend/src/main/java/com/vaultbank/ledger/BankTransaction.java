package com.vaultbank.ledger;

import com.vaultbank.account.Account;
import com.vaultbank.common.entity.AuditableEntity;
import com.vaultbank.common.exception.BusinessRuleException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * The journal header for one business event. Its money legs are {@link LedgerEntry} rows.
 * Named BankTransaction to avoid clashing with JPA/Hibernate "Transaction" types.
 * Clients see the random UUID {@code reference}, never the sequential id
 * (ids would reveal transaction volumes and invite enumeration).
 */
@Getter
@Entity
@Table(name = "transactions")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class BankTransaction extends AuditableEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, updatable = false, unique = true)
    private UUID reference;

    @Enumerated(EnumType.STRING)
    @Column(name = "transaction_type", nullable = false, updatable = false, length = 30)
    private TransactionType type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TransactionStatus status;

    @Column(nullable = false, updatable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @Column(nullable = false, length = 3)
    private String currency;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "source_account_id", updatable = false)
    private Account sourceAccount;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "destination_account_id", updatable = false)
    private Account destinationAccount;

    @Column(name = "initiated_by", updatable = false)
    private Long initiatedById;

    @Column(name = "third_party", nullable = false)
    private boolean thirdParty;

    @Column(nullable = false)
    private boolean flagged;

    @Column(length = 140)
    private String description;

    @Column(name = "reviewed_by")
    private Long reviewedById;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    @Column(name = "review_remarks", length = 500)
    private String reviewRemarks;

    @Version
    private long version;

    private BankTransaction(TransactionType type, TransactionStatus status, BigDecimal amount, Account source,
                            Account destination, Long initiatedById, boolean thirdParty, boolean flagged,
                            String description) {
        this.reference = UUID.randomUUID();
        this.type = type;
        this.status = status;
        this.amount = amount;
        this.currency = Account.DEFAULT_CURRENCY;
        this.sourceAccount = source;
        this.destinationAccount = destination;
        this.initiatedById = initiatedById;
        this.thirdParty = thirdParty;
        this.flagged = flagged;
        this.description = description;
    }

    public static BankTransaction deposit(Account destination, BigDecimal amount, Long userId, String description) {
        return new BankTransaction(TransactionType.DEPOSIT, TransactionStatus.COMPLETED, amount, null, destination,
                userId, false, false, description);
    }

    public static BankTransaction withdrawal(Account source, BigDecimal amount, Long userId, String description) {
        return new BankTransaction(TransactionType.WITHDRAWAL, TransactionStatus.COMPLETED, amount, source, null,
                userId, false, false, description);
    }

    public static BankTransaction transfer(Account source, Account destination, BigDecimal amount, Long userId,
                                           boolean thirdParty, String description) {
        return new BankTransaction(TransactionType.TRANSFER, TransactionStatus.COMPLETED, amount, source, destination,
                userId, thirdParty, false, description);
    }

    /**
     * A completed product event (FD open, payout, ...). The customer-facing account is the source
     * (money out) or the destination (money in); the internal side lives only in the ledger legs.
     * {@code initiatedById} is null for scheduled system jobs.
     */
    public static BankTransaction of(TransactionType type, BigDecimal amount, Account source, Account destination,
                                     Long initiatedById, String description) {
        return new BankTransaction(type, TransactionStatus.COMPLETED, amount, source, destination,
                initiatedById, false, false, description);
    }

    /** A high-value transfer to another customer: debited now, credited after admin approval. */
    public static BankTransaction heldTransfer(Account source, Account destination, BigDecimal amount, Long userId,
                                               String description) {
        return new BankTransaction(TransactionType.TRANSFER, TransactionStatus.PENDING_REVIEW, amount, source,
                destination, userId, true, true, description);
    }

    public boolean isPendingReview() {
        return status == TransactionStatus.PENDING_REVIEW;
    }

    public void approve(Long adminId, String remarks, Instant now) {
        markReviewed(TransactionStatus.COMPLETED, adminId, remarks, now);
    }

    public void reject(Long adminId, String remarks, Instant now) {
        markReviewed(TransactionStatus.REJECTED, adminId, remarks, now);
    }

    private void markReviewed(TransactionStatus outcome, Long adminId, String remarks, Instant now) {
        if (!isPendingReview()) {
            throw new BusinessRuleException("Transaction is not awaiting review (status: " + status + ")");
        }
        this.status = outcome;
        this.reviewedById = adminId;
        this.reviewRemarks = remarks;
        this.reviewedAt = now;
    }
}
