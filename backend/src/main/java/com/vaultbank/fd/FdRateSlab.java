package com.vaultbank.fd;

import com.vaultbank.common.entity.AuditableEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Interest rate for an inclusive tenure range, e.g. 12-23 months at 7.00%. */
@Getter
@Entity
@Table(name = "fd_rate_slabs")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class FdRateSlab extends AuditableEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "min_tenure_months", nullable = false)
    private int minTenureMonths;

    @Column(name = "max_tenure_months", nullable = false)
    private int maxTenureMonths;

    @Column(name = "annual_rate", nullable = false, precision = 5, scale = 2)
    private BigDecimal annualRate;

    @Column(name = "updated_by")
    private Long updatedById;

    /** Two admins editing the same slab: the second save fails instead of silently overwriting. */
    @Version
    private long version;

    public void changeRate(BigDecimal newRate, Long adminId) {
        this.annualRate = newRate;
        this.updatedById = adminId;
    }
}
