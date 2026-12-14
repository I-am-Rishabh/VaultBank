package com.vaultbank.loan.dto;

import com.vaultbank.loan.LoanStatus;
import java.math.BigDecimal;
import java.util.List;

/**
 * projected = true: the loan is not disbursed yet, so dates assume disbursal today.
 * After disbursal the stored schedule is returned with payment status per installment.
 */
public record LoanScheduleResponse(
        String loanNumber,
        LoanStatus status,
        boolean projected,
        BigDecimal principal,
        BigDecimal annualRate,
        BigDecimal emi,
        BigDecimal totalInterest,
        BigDecimal totalPayable,
        List<InstallmentResponse> installments) {
}
