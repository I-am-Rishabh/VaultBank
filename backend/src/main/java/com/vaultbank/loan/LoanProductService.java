package com.vaultbank.loan;

import com.vaultbank.audit.AuditAction;
import com.vaultbank.audit.AuditEntityType;
import com.vaultbank.audit.AuditEvent;
import com.vaultbank.audit.AuditService;
import com.vaultbank.common.exception.ResourceNotFoundException;
import com.vaultbank.loan.dto.LoanProductResponse;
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
public class LoanProductService {

    private final LoanProductRepository repository;
    private final LoanMapper mapper;
    private final AuditService auditService;

    @Transactional(readOnly = true)
    public List<LoanProductResponse> list() {
        return repository.findAllByOrderByIdAsc().stream().map(mapper::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public LoanProduct require(LoanType type) {
        return repository.findByLoanType(type).orElseThrow(() -> new ResourceNotFoundException("Loan product", type));
    }

    /** Admin edit (PUT /api/v1/admin/loans/products/{type}). Only new applications are priced at the new rate. */
    @Transactional
    public LoanProductResponse updateBaseRate(LoanType type, BigDecimal newRate, Long adminId) {
        LoanProduct product = require(type);
        BigDecimal old = product.getBaseRate();
        product.changeBaseRate(newRate.setScale(2, RoundingMode.HALF_EVEN), adminId);
        log.info("Admin {} changed {} loan base rate from {}% to {}%", adminId, type, old, product.getBaseRate());
        auditService.record(AuditEvent.of(AuditAction.LOAN_RATE_CHANGED, AuditEntityType.LOAN_PRODUCT, type)
                .by(adminId).details("%s%% -> %s%%".formatted(old, product.getBaseRate())));
        return mapper.toResponse(product);
    }
}
