package com.vaultbank.fd;

import com.vaultbank.audit.AuditAction;
import com.vaultbank.audit.AuditEntityType;
import com.vaultbank.audit.AuditEvent;
import com.vaultbank.audit.AuditService;
import com.vaultbank.common.exception.BusinessRuleException;
import com.vaultbank.common.exception.ResourceNotFoundException;
import com.vaultbank.fd.dto.FdRateResponse;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class FdRateService {

    private final FdRateSlabRepository slabRepository;
    private final FdProperties properties;
    private final AuditService auditService;

    @Transactional(readOnly = true)
    public RateBreakdown rateFor(int tenureMonths, boolean seniorCitizen) {
        BigDecimal base = slabRepository.findSlabFor(tenureMonths)
                .map(FdRateSlab::getAnnualRate)
                .orElseThrow(() -> new BusinessRuleException(
                        "No FD interest rate is configured for a tenure of " + tenureMonths + " months"));
        BigDecimal bonus = seniorCitizen ? properties.seniorCitizenBonus() : BigDecimal.ZERO;
        return new RateBreakdown(scale(base), scale(bonus), scale(base.add(bonus)));
    }

    @Transactional(readOnly = true)
    public List<FdRateResponse> listRates() {
        return slabRepository.findAllByOrderByMinTenureMonthsAsc().stream().map(this::toResponse).toList();
    }

    /**
     * Admin edit (PUT /api/v1/admin/fds/rates/{id}). Affects only FDs booked or renewed AFTER the change:
     * every existing FD keeps the rate locked at its booking.
     */
    @Transactional
    public FdRateResponse updateRate(Long slabId, BigDecimal newRate, Long adminId) {
        FdRateSlab slab = slabRepository.findById(slabId)
                .orElseThrow(() -> new ResourceNotFoundException("FD rate slab", slabId));
        BigDecimal old = slab.getAnnualRate();
        slab.changeRate(scale(newRate), adminId);
        log.info("Admin {} changed FD rate for {}-{} months from {}% to {}%", adminId,
                slab.getMinTenureMonths(), slab.getMaxTenureMonths(), old, slab.getAnnualRate());
        auditService.record(AuditEvent.of(AuditAction.FD_RATE_CHANGED, AuditEntityType.FD_RATE_SLAB, slab.getId())
                .by(adminId).details("%d-%d months: %s%% -> %s%%".formatted(slab.getMinTenureMonths(),
                        slab.getMaxTenureMonths(), old, slab.getAnnualRate())));
        return toResponse(slab);
    }

    private FdRateResponse toResponse(FdRateSlab slab) {
        return new FdRateResponse(slab.getId(), slab.getMinTenureMonths(), slab.getMaxTenureMonths(),
                scale(slab.getAnnualRate()), scale(slab.getAnnualRate().add(properties.seniorCitizenBonus())));
    }

    private static BigDecimal scale(BigDecimal rate) {
        return rate.setScale(2, RoundingMode.HALF_EVEN);
    }
}
