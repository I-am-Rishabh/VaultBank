package com.vaultbank.loan;

import com.vaultbank.account.Account;
import com.vaultbank.common.entity.AuditableEntity;
import com.vaultbank.common.exception.BusinessRuleException;
import com.vaultbank.common.util.MoneyUtils;
import com.vaultbank.credit.RiskBand;
import com.vaultbank.user.User;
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
import java.time.LocalDate;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * A loan application and, once disbursed, the running loan. The offer (rate, EMI) and the
 * credit inputs behind the decision are frozen at application time. Every status change goes
 * through {@link #moveTo}, which enforces {@link LoanStatus#canTransitionTo}.
 */
@Getter
@Entity
@Table(name = "loans")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Loan extends AuditableEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "loan_number", nullable = false, updatable = false, length = 20)
    private String loanNumber;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, updatable = false)
    private User user;

    @Enumerated(EnumType.STRING)
    @Column(name = "loan_type", nullable = false, updatable = false, length = 20)
    private LoanType loanType;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "disbursement_account_id", nullable = false, updatable = false)
    private Account disbursementAccount;

    @Column(nullable = false, updatable = false, precision = 19, scale = 2)
    private BigDecimal principal;

    @Column(name = "tenure_months", nullable = false, updatable = false)
    private int tenureMonths;

    @Column(name = "annual_rate", updatable = false, precision = 5, scale = 2)
    private BigDecimal annualRate;

    @Column(updatable = false, precision = 19, scale = 2)
    private BigDecimal emi;

    @Column(name = "credit_score", nullable = false, updatable = false)
    private int creditScore;

    @Enumerated(EnumType.STRING)
    @Column(name = "risk_band", nullable = false, updatable = false, length = 20)
    private RiskBand riskBand;

    @Column(name = "monthly_income", nullable = false, updatable = false, precision = 19, scale = 2)
    private BigDecimal monthlyIncome;

    @Column(name = "existing_emis", nullable = false, updatable = false, precision = 19, scale = 2)
    private BigDecimal existingEmis;

    @Column(updatable = false, precision = 7, scale = 4)
    private BigDecimal foir;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private LoanStatus status;

    @Column(name = "decision_reason", length = 500)
    private String decisionReason;

    @Column(name = "decided_by")
    private Long decidedById;

    @Column(name = "decided_at")
    private Instant decidedAt;

    @Column(name = "review_remarks", length = 500)
    private String reviewRemarks;

    @Column(name = "outstanding_principal", nullable = false, precision = 19, scale = 2)
    private BigDecimal outstandingPrincipal;

    @Column(name = "disbursed_on")
    private LocalDate disbursedOn;

    @Column(name = "closed_on")
    private LocalDate closedOn;

    @Version
    private long version;

    private Loan(String loanNumber, User user, LoanType loanType, Account disbursementAccount, BigDecimal principal,
                 int tenureMonths, int creditScore, BigDecimal monthlyIncome, BigDecimal existingEmis,
                 EligibilityDecision decision) {
        this.loanNumber = loanNumber;
        this.user = user;
        this.loanType = loanType;
        this.disbursementAccount = disbursementAccount;
        this.principal = MoneyUtils.normalize(principal);
        this.tenureMonths = tenureMonths;
        this.annualRate = decision.annualRate();
        this.emi = decision.emi();
        this.creditScore = creditScore;
        this.riskBand = decision.band();
        this.monthlyIncome = monthlyIncome;
        this.existingEmis = MoneyUtils.normalize(existingEmis);
        this.foir = decision.foir();
        this.status = LoanStatus.APPLIED;
        this.outstandingPrincipal = MoneyUtils.zero();
    }

    /** Records the application and immediately applies the policy's verdict. */
    public static Loan apply(String loanNumber, User user, LoanType loanType, Account disbursementAccount,
                             BigDecimal principal, int tenureMonths, int creditScore, BigDecimal existingEmis,
                             EligibilityDecision decision, Instant now) {
        Loan loan = new Loan(loanNumber, user, loanType, disbursementAccount, principal, tenureMonths, creditScore,
                user.getMonthlyIncome(), existingEmis, decision);
        switch (decision.outcome()) {
            case AUTO_APPROVE -> loan.decide(LoanStatus.APPROVED, null, now,
                    "Auto-approved: credit score %d (%s)".formatted(creditScore, decision.band()), null);
            case MANUAL_REVIEW -> {
                loan.moveTo(LoanStatus.UNDER_REVIEW);
                loan.decisionReason = decision.reasonText();
            }
            case REJECT -> loan.decide(LoanStatus.REJECTED, null, now, decision.reasonText(), null);
        }
        return loan;
    }

    public static String formatNumber(long sequenceValue) {
        return "LN%08d".formatted(sequenceValue);
    }

    public boolean isOwnedBy(Long userId) {
        return user.getId().equals(userId);
    }

    public void approve(Long adminId, String remarks, Instant now) {
        requireStatus(LoanStatus.UNDER_REVIEW, "approved");
        decide(LoanStatus.APPROVED, adminId, now, decisionReason, remarks);
    }

    public void reject(Long adminId, String remarks, Instant now) {
        requireStatus(LoanStatus.UNDER_REVIEW, "rejected");
        decide(LoanStatus.REJECTED, adminId, now, "Rejected by loan officer", remarks);
    }

    public void disburse(LocalDate on) {
        requireStatus(LoanStatus.APPROVED, "accepted");
        moveTo(LoanStatus.DISBURSED);
        this.outstandingPrincipal = principal;
        this.disbursedOn = on;
    }

    public void repayPrincipal(BigDecimal amount) {
        BigDecimal remaining = outstandingPrincipal.subtract(amount);
        if (remaining.signum() < 0) {
            throw new IllegalStateException("Repayment exceeds outstanding principal of " + loanNumber);
        }
        this.outstandingPrincipal = MoneyUtils.normalize(remaining);
    }

    public void markOverdue() {
        if (status != LoanStatus.OVERDUE) {
            moveTo(LoanStatus.OVERDUE);
        }
    }

    /** All overdue installments have been paid: back to a normal running loan. */
    public void markCurrent() {
        if (status == LoanStatus.OVERDUE) {
            moveTo(LoanStatus.DISBURSED);
        }
    }

    public void close(LocalDate on) {
        if (outstandingPrincipal.signum() != 0) {
            throw new BusinessRuleException("Loan " + loanNumber + " still has principal outstanding");
        }
        moveTo(LoanStatus.CLOSED);
        this.closedOn = on;
    }

    private void decide(LoanStatus outcome, Long adminId, Instant now, String reason, String remarks) {
        moveTo(outcome);
        this.decidedById = adminId;
        this.decidedAt = now;
        this.decisionReason = reason;
        this.reviewRemarks = remarks;
    }

    private void requireStatus(LoanStatus expected, String action) {
        if (status != expected) {
            throw new BusinessRuleException("Loan %s cannot be %s: it is %s (must be %s)"
                    .formatted(loanNumber, action, status, expected));
        }
    }

    private void moveTo(LoanStatus next) {
        if (!status.canTransitionTo(next)) {
            throw new BusinessRuleException("Loan %s cannot move from %s to %s".formatted(loanNumber, status, next));
        }
        this.status = next;
    }
}
