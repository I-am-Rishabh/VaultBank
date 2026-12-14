package com.vaultbank.loan;

import com.vaultbank.common.entity.AuditableEntity;
import com.vaultbank.common.exception.BusinessRuleException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Base rate and limits for one loan type. The base rate is admin-editable; existing loans keep their rate. */
@Getter
@Entity
@Table(name = "loan_products")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class LoanProduct extends AuditableEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(name = "loan_type", nullable = false, updatable = false, length = 20)
    private LoanType loanType;

    @Column(name = "base_rate", nullable = false, precision = 5, scale = 2)
    private BigDecimal baseRate;

    @Column(name = "min_amount", nullable = false, precision = 19, scale = 2)
    private BigDecimal minAmount;

    @Column(name = "max_amount", nullable = false, precision = 19, scale = 2)
    private BigDecimal maxAmount;

    @Column(name = "min_tenure_months", nullable = false)
    private int minTenureMonths;

    @Column(name = "max_tenure_months", nullable = false)
    private int maxTenureMonths;

    @Column(name = "updated_by")
    private Long updatedById;

    @Version
    private long version;

    /** Product limits are request validation (422), not a credit decision. */
    public void requireWithinLimits(BigDecimal amount, int tenureMonths) {
        if (amount.compareTo(minAmount) < 0 || amount.compareTo(maxAmount) > 0) {
            throw new BusinessRuleException("%s loan amount must be between INR %s and INR %s"
                    .formatted(loanType, minAmount, maxAmount));
        }
        if (tenureMonths < minTenureMonths || tenureMonths > maxTenureMonths) {
            throw new BusinessRuleException("%s loan tenure must be between %d and %d months"
                    .formatted(loanType, minTenureMonths, maxTenureMonths));
        }
    }

    public void changeBaseRate(BigDecimal newRate, Long adminId) {
        this.baseRate = newRate;
        this.updatedById = adminId;
    }
}
