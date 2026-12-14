package com.vaultbank.loan.dto;

import com.vaultbank.credit.RiskBand;
import com.vaultbank.loan.EligibilityDecision;
import com.vaultbank.loan.LoanType;
import java.math.BigDecimal;
import java.util.List;

/** What applying would produce, with the full amortization schedule. Nothing is stored. */
public record LoanPreviewResponse(
        LoanType loanType,
        BigDecimal amount,
        int tenureMonths,
        int creditScore,
        RiskBand riskBand,
        EligibilityDecision.Outcome expectedOutcome,
        List<String> reasons,
        BigDecimal baseRate,
        BigDecimal annualRate,
        BigDecimal emi,
        BigDecimal existingEmis,
        BigDecimal foir,
        BigDecimal maxEligibleAmount,
        BigDecimal totalInterest,
        BigDecimal totalPayable,
        List<InstallmentResponse> schedule) {
}
