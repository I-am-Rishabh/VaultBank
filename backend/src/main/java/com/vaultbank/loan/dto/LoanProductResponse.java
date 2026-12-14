package com.vaultbank.loan.dto;

import com.vaultbank.loan.LoanType;
import java.math.BigDecimal;

public record LoanProductResponse(
        LoanType loanType,
        BigDecimal baseRate,
        BigDecimal minAmount,
        BigDecimal maxAmount,
        int minTenureMonths,
        int maxTenureMonths) {
}
