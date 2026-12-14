package com.vaultbank.fd;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Expected values were computed independently (outside Java) from the textbook formulas. */
class FdCalculatorTest {

    private static final BigDecimal LAKH = new BigDecimal("100000.00");

    @ParameterizedTest(name = "{0} at {1}% for {2} months -> {3}")
    @CsvSource({
            "100000.00, 7.00, 12, 107185.90",   // (1 + 0.07/4)^4
            "250000.00, 7.50, 60, 362487.01",   // (1 + 0.075/4)^20
            "100000.00, 6.50,  7, 103835.82",   // 2 full quarters compounded + 1 month simple
            "1000.00,   6.50,  6, 1032.76"
    })
    void maturityAmountMatchesQuarterlyCompounding(String principal, String rate, int months, String expected) {
        assertThat(FdCalculator.maturityAmount(new BigDecimal(principal), new BigDecimal(rate), months))
                .isEqualTo(new BigDecimal(expected));
    }

    @Test
    void forWholeQuartersItEqualsTheTextbookFormulaToThePaisa() {
        for (int months = 6; months <= 60; months += 3) {
            double years = months / 12.0;
            double textbook = 123456.78 * Math.pow(1 + 0.0725 / 4, 4 * years);
            BigDecimal ours = FdCalculator.maturityAmount(new BigDecimal("123456.78"), new BigDecimal("7.25"), months);
            assertThat(ours.doubleValue()).as("%d months", months).isCloseTo(textbook, org.assertj.core.data.Offset.offset(0.01));
        }
    }

    @Test
    void resultIsAlwaysScaleTwo() {
        assertThat(FdCalculator.maturityAmount(new BigDecimal("1000"), new BigDecimal("6.5"), 13).scale()).isEqualTo(2);
    }

    @Test
    void valueAfterSixMonthsAtPenaltyRate() {
        LocalDate start = LocalDate.of(2026, 1, 15);
        assertThat(FdCalculator.valueAfterHolding(LAKH, new BigDecimal("6.00"), start, start.plusMonths(6)))
                .isEqualTo(new BigDecimal("103022.50"));
    }

    @Test
    void leftoverDaysEarnSimpleInterestOnTheCompoundedAmount() {
        // 1 Jan -> 11 Apr: one full quarter (to 1 Apr) + 10 days
        assertThat(FdCalculator.valueAfterHolding(LAKH, new BigDecimal("6.00"),
                LocalDate.of(2026, 1, 1), LocalDate.of(2026, 4, 11)))
                .isEqualTo(new BigDecimal("101666.85"));
    }

    @Test
    void sameDayOrZeroRateEarnsNothing() {
        LocalDate day = LocalDate.of(2026, 1, 1);
        assertThat(FdCalculator.valueAfterHolding(LAKH, new BigDecimal("7.00"), day, day)).isEqualTo(LAKH);
        assertThat(FdCalculator.valueAfterHolding(LAKH, BigDecimal.ZERO, day, day.plusYears(1))).isEqualTo(LAKH);
    }

    @Test
    void holdingTheFullTermAtTheSameRateMatchesMaturityForWholeQuarters() {
        LocalDate start = LocalDate.of(2026, 3, 31);
        assertThat(FdCalculator.valueAfterHolding(LAKH, new BigDecimal("7.00"), start, start.plusMonths(12)))
                .isEqualTo(FdCalculator.maturityAmount(LAKH, new BigDecimal("7.00"), 12));
    }
}
