package com.vaultbank.fd.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/** What closing the FD today would pay, so the customer sees the penalty before confirming. */
public record PrematureWithdrawalQuote(
        String fdNumber,
        BigDecimal principal,
        BigDecimal bookedRate,
        BigDecimal effectiveRate,
        LocalDate startDate,
        LocalDate withdrawalDate,
        long daysHeld,
        BigDecimal interest,
        BigDecimal payoutAmount,
        BigDecimal interestAtMaturity) {
}
