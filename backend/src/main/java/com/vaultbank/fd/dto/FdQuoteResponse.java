package com.vaultbank.fd.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/** What the customer sees BEFORE confirming: nothing is booked or debited. */
public record FdQuoteResponse(
        BigDecimal principal,
        int tenureMonths,
        BigDecimal baseRate,
        BigDecimal seniorCitizenBonus,
        BigDecimal annualRate,
        LocalDate startDate,
        LocalDate maturityDate,
        BigDecimal maturityAmount,
        BigDecimal interestEarned) {
}
