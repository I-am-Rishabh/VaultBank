package com.vaultbank.loan.dto;

import com.vaultbank.loan.InstallmentStatus;
import java.math.BigDecimal;
import java.time.LocalDate;

/** One schedule row. status, lateFee and paidOn are null in a projected (not yet disbursed) schedule. */
public record InstallmentResponse(
        int number,
        LocalDate dueDate,
        BigDecimal emi,
        BigDecimal principal,
        BigDecimal interest,
        BigDecimal closingBalance,
        InstallmentStatus status,
        BigDecimal lateFee,
        LocalDate paidOn) {
}
