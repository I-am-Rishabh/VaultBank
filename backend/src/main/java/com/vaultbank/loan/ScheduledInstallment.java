package com.vaultbank.loan;

import java.math.BigDecimal;
import java.time.LocalDate;

/** One row of an amortization schedule: emi = principal + interest. */
public record ScheduledInstallment(int number, LocalDate dueDate, BigDecimal emi, BigDecimal principal,
                                   BigDecimal interest, BigDecimal closingBalance) {
}
