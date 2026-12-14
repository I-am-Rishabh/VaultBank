package com.vaultbank.loan.dto;

import com.vaultbank.credit.RiskBand;
import com.vaultbank.loan.LoanStatus;
import com.vaultbank.loan.LoanType;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

public record LoanResponse(
        Long id,
        String loanNumber,
        LoanType loanType,
        BigDecimal principal,
        int tenureMonths,
        BigDecimal annualRate,
        BigDecimal emi,
        int creditScore,
        RiskBand riskBand,
        BigDecimal foir,
        LoanStatus status,
        String decisionReason,
        String reviewRemarks,
        String disbursementAccountNumber,
        BigDecimal outstandingPrincipal,
        Instant appliedAt,
        Instant decidedAt,
        LocalDate disbursedOn,
        LocalDate closedOn) {
}
