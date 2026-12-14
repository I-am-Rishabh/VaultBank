package com.vaultbank.fd.dto;

import com.vaultbank.fd.FdStatus;
import com.vaultbank.fd.PayoutMode;
import java.math.BigDecimal;
import java.time.LocalDate;

public record FdResponse(
        Long id,
        String fdNumber,
        String linkedAccountNumber,
        BigDecimal principal,
        BigDecimal annualRate,
        boolean seniorCitizenBonus,
        int tenureMonths,
        PayoutMode payoutMode,
        LocalDate startDate,
        LocalDate maturityDate,
        BigDecimal maturityAmount,
        BigDecimal interestAtMaturity,
        FdStatus status,
        LocalDate closedOn,
        BigDecimal interestPaid,
        BigDecimal amountPaid,
        String renewedFromFdNumber) {
}
