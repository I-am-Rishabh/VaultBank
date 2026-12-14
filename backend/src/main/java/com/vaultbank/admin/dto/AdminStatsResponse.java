package com.vaultbank.admin.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;

/** A dashboard snapshot. All figures come from ONE database snapshot, so they are consistent with each other. */
public record AdminStatsResponse(
        Instant generatedAt,
        LocalDate businessDate,
        Customers customers,
        Accounts accounts,
        Today today,
        PendingReviews pendingReviews,
        FixedDeposits fixedDeposits,
        Loans loans) {

    public record Customers(long total, long disabled, long seniorCitizens, long registeredToday) {
    }

    public record Accounts(long total, long active, long frozen, long closed, BigDecimal totalCustomerBalance) {
    }

    public record Today(long transactions, BigDecimal deposits, BigDecimal withdrawals, BigDecimal transfers) {
    }

    public record PendingReviews(long transfers, BigDecimal transferAmount, long loans) {
    }

    public record FixedDeposits(long active, BigDecimal principal, BigDecimal interestPaidToDate) {
    }

    public record Loans(Map<String, Long> countByStatus, BigDecimal outstandingPrincipal, BigDecimal interestEarned,
                        BigDecimal feesEarned) {
    }
}
