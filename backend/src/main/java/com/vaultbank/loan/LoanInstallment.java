package com.vaultbank.loan;

import com.vaultbank.common.entity.AuditableEntity;
import com.vaultbank.common.util.MoneyUtils;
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
import java.time.LocalDate;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** One EMI of a disbursed loan. The amounts are fixed at disbursal; only payment state changes. */
@Getter
@Entity
@Table(name = "loan_installments")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class LoanInstallment extends AuditableEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "loan_id", nullable = false, updatable = false)
    private Loan loan;

    @Column(name = "installment_number", nullable = false, updatable = false)
    private int installmentNumber;

    @Column(name = "due_date", nullable = false, updatable = false)
    private LocalDate dueDate;

    @Column(name = "emi_amount", nullable = false, updatable = false, precision = 19, scale = 2)
    private BigDecimal emiAmount;

    @Column(name = "principal_component", nullable = false, updatable = false, precision = 19, scale = 2)
    private BigDecimal principalComponent;

    @Column(name = "interest_component", nullable = false, updatable = false, precision = 19, scale = 2)
    private BigDecimal interestComponent;

    @Column(name = "closing_balance", nullable = false, updatable = false, precision = 19, scale = 2)
    private BigDecimal closingBalance;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private InstallmentStatus status;

    @Column(name = "late_fee", nullable = false, precision = 19, scale = 2)
    private BigDecimal lateFee;

    @Column(name = "paid_on")
    private LocalDate paidOn;

    @Column(name = "payment_transaction_id")
    private Long paymentTransactionId;

    @Version
    private long version;

    public static LoanInstallment of(Loan loan, ScheduledInstallment row) {
        LoanInstallment i = new LoanInstallment();
        i.loan = loan;
        i.installmentNumber = row.number();
        i.dueDate = row.dueDate();
        i.emiAmount = row.emi();
        i.principalComponent = row.principal();
        i.interestComponent = row.interest();
        i.closingBalance = row.closingBalance();
        i.status = InstallmentStatus.PENDING;
        i.lateFee = MoneyUtils.zero();
        return i;
    }

    /** What the auto-debit must collect: the EMI plus any late fee already charged. */
    public BigDecimal amountDue() {
        return emiAmount.add(lateFee);
    }

    public void markPaid(LocalDate on, Long transactionId) {
        if (status == InstallmentStatus.PAID) {
            throw new IllegalStateException("Installment already paid");
        }
        this.status = InstallmentStatus.PAID;
        this.paidOn = on;
        this.paymentTransactionId = transactionId;
    }

    /**
     * First miss only: charges the late fee and flags the installment. Returns false if it was
     * already overdue, so a customer is never fined (or reported) twice for the same EMI.
     */
    public boolean markMissed(BigDecimal fee) {
        if (status != InstallmentStatus.PENDING) {
            return false;
        }
        this.status = InstallmentStatus.OVERDUE;
        this.lateFee = MoneyUtils.normalize(fee);
        return true;
    }
}
