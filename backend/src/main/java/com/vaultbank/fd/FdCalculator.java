package com.vaultbank.fd;

import com.vaultbank.common.util.MoneyUtils;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * Pure FD interest maths. No Spring, no state, so it is trivially unit-testable.
 * <p>
 * The textbook formula is A = P x (1 + r/4)^(4t). For a 7-month FD, 4t = 2.33 and BigDecimal
 * has no fractional power; falling back to Math.pow(double) would bring binary floating-point
 * error into money. Indian banks use the same convention as this class:
 * <ul>
 *   <li>compound quarterly for every FULL quarter: P x (1 + r/4)^q</li>
 *   <li>then simple interest for the leftover period on the compounded amount</li>
 * </ul>
 * For tenures that are a multiple of 3 months this is exactly the textbook formula.
 * All intermediate steps use 34-digit precision and round to paise once, at the end.
 */
public final class FdCalculator {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final BigDecimal QUARTERS_PER_YEAR = BigDecimal.valueOf(4);
    private static final BigDecimal MONTHS_PER_YEAR = BigDecimal.valueOf(12);
    private static final BigDecimal DAYS_PER_YEAR = BigDecimal.valueOf(365);

    private FdCalculator() {
    }

    /** Value at maturity of a deposit held for the full {@code tenureMonths}. */
    public static BigDecimal maturityAmount(BigDecimal principal, BigDecimal annualRatePercent, int tenureMonths) {
        BigDecimal r = annualRatePercent.divide(HUNDRED, MoneyUtils.CALC);
        int fullQuarters = tenureMonths / 3;
        int leftoverMonths = tenureMonths % 3;

        BigDecimal compounded = compoundQuarterly(principal, r, fullQuarters);
        BigDecimal simpleFactor = BigDecimal.ONE.add(
                r.multiply(BigDecimal.valueOf(leftoverMonths)).divide(MONTHS_PER_YEAR, MoneyUtils.CALC), MoneyUtils.CALC);
        return MoneyUtils.normalize(compounded.multiply(simpleFactor, MoneyUtils.CALC));
    }

    /**
     * Value of a deposit withdrawn on {@code end} after starting on {@code start}: full quarters
     * (counted in calendar months) are compounded, and the remaining days earn simple interest (actual/365).
     */
    public static BigDecimal valueAfterHolding(BigDecimal principal, BigDecimal annualRatePercent,
                                               LocalDate start, LocalDate end) {
        if (annualRatePercent.signum() <= 0 || !end.isAfter(start)) {
            return MoneyUtils.normalize(principal);
        }
        BigDecimal r = annualRatePercent.divide(HUNDRED, MoneyUtils.CALC);
        long fullMonths = ChronoUnit.MONTHS.between(start, end);
        int fullQuarters = (int) (fullMonths / 3);
        LocalDate lastQuarterBoundary = start.plusMonths(fullQuarters * 3L);
        long leftoverDays = ChronoUnit.DAYS.between(lastQuarterBoundary, end);

        BigDecimal compounded = compoundQuarterly(principal, r, fullQuarters);
        BigDecimal simpleFactor = BigDecimal.ONE.add(
                r.multiply(BigDecimal.valueOf(leftoverDays)).divide(DAYS_PER_YEAR, MoneyUtils.CALC), MoneyUtils.CALC);
        return MoneyUtils.normalize(compounded.multiply(simpleFactor, MoneyUtils.CALC));
    }

    private static BigDecimal compoundQuarterly(BigDecimal principal, BigDecimal annualRate, int quarters) {
        BigDecimal perQuarter = BigDecimal.ONE.add(annualRate.divide(QUARTERS_PER_YEAR, MoneyUtils.CALC), MoneyUtils.CALC);
        return principal.multiply(perQuarter.pow(quarters, MoneyUtils.CALC), MoneyUtils.CALC);
    }
}
