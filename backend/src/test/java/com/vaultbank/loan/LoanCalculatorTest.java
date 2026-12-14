package com.vaultbank.loan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.Test;

class LoanCalculatorTest {

    /** Expected values computed independently (double-precision formula, rounded to paise). */
    @ParameterizedTest(name = "{0} at {1}% for {2} months = {3}")
    @CsvSource({
            "100000, 12, 12, 8884.88",
            "500000, 10.5, 60, 10746.95",
            "300000, 11, 12, 26514.50",
            "200000, 12, 24, 9414.69",
            "1500000, 11, 12, 132572.49",
            "100000, 11, 6, 17205.45"
    })
    void emiMatchesTheStandardFormula(String principal, String rate, int months, String expected) {
        assertThat(LoanCalculator.emi(new BigDecimal(principal), new BigDecimal(rate), months))
                .isEqualByComparingTo(expected);
    }

    @Test
    void zeroRateSplitsPrincipalEvenly() {
        assertThat(LoanCalculator.emi(new BigDecimal("12000"), BigDecimal.ZERO, 12)).isEqualByComparingTo("1000.00");
    }

    @Test
    void rejectsNonPositiveInputs() {
        assertThatThrownBy(() -> LoanCalculator.emi(BigDecimal.ZERO, BigDecimal.TEN, 12))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> LoanCalculator.emi(BigDecimal.TEN, BigDecimal.TEN, 0))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @CsvSource({"100000, 12, 12", "500000, 10.5, 60", "2500000, 8.5, 240", "10000, 11, 6"})
    void scheduleRepaysExactlyThePrincipalAndEndsAtZero(String principal, String rate, int months) {
        BigDecimal p = new BigDecimal(principal).setScale(2);
        BigDecimal emi = LoanCalculator.emi(p, new BigDecimal(rate), months);
        List<ScheduledInstallment> rows = LoanCalculator.schedule(p, new BigDecimal(rate), months,
                LocalDate.of(2026, 1, 15), 5);

        assertThat(rows).hasSize(months);
        assertThat(rows.stream().map(ScheduledInstallment::principal).reduce(BigDecimal.ZERO, BigDecimal::add))
                .isEqualByComparingTo(p);
        assertThat(rows.getLast().closingBalance()).isEqualByComparingTo("0");
        for (ScheduledInstallment row : rows) {
            assertThat(row.emi()).isEqualByComparingTo(row.principal().add(row.interest()));
            assertThat(row.principal()).isPositive();
            assertThat(row.interest().signum()).isNotNegative();
        }
        // every installment but the last is the flat EMI; the last differs by at most a few paise
        rows.subList(0, months - 1).forEach(r -> assertThat(r.emi()).isEqualByComparingTo(emi));
        assertThat(rows.getLast().emi().subtract(emi).abs()).isLessThanOrEqualTo(new BigDecimal("1.00"));
    }

    @Test
    void firstScheduleRowSplitsInterestOnTheFullBalance() {
        ScheduledInstallment first = LoanCalculator.schedule(new BigDecimal("100000.00"), new BigDecimal("12"), 12,
                LocalDate.of(2026, 1, 15), 5).getFirst();
        assertThat(first.interest()).isEqualByComparingTo("1000.00"); // 1% of 1,00,000
        assertThat(first.principal()).isEqualByComparingTo("7884.88");
        assertThat(first.closingBalance()).isEqualByComparingTo("92115.12");
    }

    @Test
    void dueDatesFallOnTheEmiDayOfEachFollowingMonth() {
        assertThat(LoanCalculator.dueDate(LocalDate.of(2026, 1, 31), 1, 5)).isEqualTo(LocalDate.of(2026, 2, 5));
        assertThat(LoanCalculator.dueDate(LocalDate.of(2026, 1, 3), 1, 5)).isEqualTo(LocalDate.of(2026, 2, 5));
        assertThat(LoanCalculator.dueDate(LocalDate.of(2026, 11, 20), 2, 5)).isEqualTo(LocalDate.of(2027, 1, 5));
        // a day past the month's end is clamped
        assertThat(LoanCalculator.dueDate(LocalDate.of(2026, 1, 10), 1, 31)).isEqualTo(LocalDate.of(2026, 2, 28));
    }
}
