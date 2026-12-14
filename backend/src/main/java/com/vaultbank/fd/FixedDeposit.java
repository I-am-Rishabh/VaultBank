package com.vaultbank.fd;

import com.vaultbank.account.Account;
import com.vaultbank.common.entity.AuditableEntity;
import com.vaultbank.common.exception.BusinessRuleException;
import com.vaultbank.common.util.MoneyUtils;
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
import java.time.LocalDate;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * A fixed deposit. Rate, maturity date and maturity amount are fixed when it is booked;
 * only the closure fields change afterwards, through the state-transition methods below.
 */
@Getter
@Entity
@Table(name = "fixed_deposits")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class FixedDeposit extends AuditableEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "fd_number", nullable = false, updatable = false, length = 20)
    private String fdNumber;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, updatable = false)
    private User user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "linked_account_id", nullable = false, updatable = false)
    private Account linkedAccount;

    @Column(nullable = false, updatable = false, precision = 19, scale = 2)
    private BigDecimal principal;

    @Column(name = "annual_rate", nullable = false, updatable = false, precision = 5, scale = 2)
    private BigDecimal annualRate;

    @Column(name = "senior_citizen_bonus", nullable = false, updatable = false)
    private boolean seniorCitizenBonus;

    @Column(name = "tenure_months", nullable = false, updatable = false)
    private int tenureMonths;

    @Enumerated(EnumType.STRING)
    @Column(name = "payout_mode", nullable = false, updatable = false, length = 20)
    private PayoutMode payoutMode;

    @Column(name = "start_date", nullable = false, updatable = false)
    private LocalDate startDate;

    @Column(name = "maturity_date", nullable = false, updatable = false)
    private LocalDate maturityDate;

    @Column(name = "maturity_amount", nullable = false, updatable = false, precision = 19, scale = 2)
    private BigDecimal maturityAmount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 25)
    private FdStatus status;

    @Column(name = "closed_on")
    private LocalDate closedOn;

    @Column(name = "interest_paid", precision = 19, scale = 2)
    private BigDecimal interestPaid;

    @Column(name = "amount_paid", precision = 19, scale = 2)
    private BigDecimal amountPaid;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "renewed_from_id", updatable = false)
    private FixedDeposit renewedFrom;

    @Version
    private long version;

    private FixedDeposit(String fdNumber, User user, Account linkedAccount, BigDecimal principal, BigDecimal annualRate,
                         boolean seniorCitizenBonus, int tenureMonths, PayoutMode payoutMode, LocalDate startDate,
                         FixedDeposit renewedFrom) {
        this.fdNumber = fdNumber;
        this.user = user;
        this.linkedAccount = linkedAccount;
        this.principal = MoneyUtils.normalize(principal);
        this.annualRate = annualRate;
        this.seniorCitizenBonus = seniorCitizenBonus;
        this.tenureMonths = tenureMonths;
        this.payoutMode = payoutMode;
        this.startDate = startDate;
        this.maturityDate = startDate.plusMonths(tenureMonths);
        this.maturityAmount = FdCalculator.maturityAmount(this.principal, annualRate, tenureMonths);
        this.status = FdStatus.ACTIVE;
        this.renewedFrom = renewedFrom;
    }

    public static FixedDeposit open(String fdNumber, User owner, Account linkedAccount, BigDecimal principal,
                                    RateBreakdown rate, int tenureMonths, PayoutMode payoutMode, LocalDate startDate,
                                    FixedDeposit renewedFrom) {
        return new FixedDeposit(fdNumber, owner, linkedAccount, principal, rate.annualRate(), rate.seniorBonusApplied(),
                tenureMonths, payoutMode, startDate, renewedFrom);
    }

    /** "FD" + 8 digits from the DB sequence, e.g. FD00000042. */
    public static String formatNumber(long sequenceValue) {
        return "FD%08d".formatted(sequenceValue);
    }

    public BigDecimal interestAtMaturity() {
        return maturityAmount.subtract(principal);
    }

    public boolean isActive() {
        return status == FdStatus.ACTIVE;
    }

    public boolean isOwnedBy(Long userId) {
        return user.getId().equals(userId);
    }

    public void payOutAtMaturity() {
        close(FdStatus.MATURED, maturityDate, interestAtMaturity());
    }

    public void renewAtMaturity() {
        close(FdStatus.RENEWED, maturityDate, interestAtMaturity());
    }

    public void closePrematurely(LocalDate on, BigDecimal interest) {
        if (!on.isBefore(maturityDate)) {
            throw new BusinessRuleException("FD " + fdNumber + " has reached maturity; it is settled automatically");
        }
        close(FdStatus.PREMATURELY_CLOSED, on, interest);
    }

    private void close(FdStatus outcome, LocalDate on, BigDecimal interest) {
        if (!isActive()) {
            throw new BusinessRuleException("FD " + fdNumber + " is already " + status);
        }
        this.status = outcome;
        this.closedOn = on;
        this.interestPaid = MoneyUtils.normalize(interest);
        this.amountPaid = MoneyUtils.normalize(principal.add(interest));
    }
}
