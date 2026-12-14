package com.vaultbank.common.util;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.Objects;

/**
 * The only place that decides how money is rounded.
 * <ul>
 *   <li>Scale 2 (paise) for every stored or displayed amount.</li>
 *   <li>HALF_EVEN ("banker's rounding"): rounding .5 to the even neighbour means that over
 *       millions of interest postings, the rounding errors cancel out instead of always
 *       favouring one side, as HALF_UP does.</li>
 *   <li>Intermediate maths (compound interest, EMI) uses {@link #CALC} (34 significant digits)
 *       and is rounded to scale 2 once, at the end.</li>
 * </ul>
 */
public final class MoneyUtils {

    public static final int SCALE = 2;
    public static final RoundingMode ROUNDING = RoundingMode.HALF_EVEN;
    public static final MathContext CALC = MathContext.DECIMAL128;

    private MoneyUtils() {
    }

    /** Rounds to scale 2 with HALF_EVEN. */
    public static BigDecimal normalize(BigDecimal amount) {
        Objects.requireNonNull(amount, "amount must not be null");
        return amount.setScale(SCALE, ROUNDING);
    }

    /** Parses a decimal string. Use strings, never doubles: {@code new BigDecimal(0.1)} is not 0.1. */
    public static BigDecimal of(String amount) {
        return normalize(new BigDecimal(amount));
    }

    public static BigDecimal zero() {
        return BigDecimal.ZERO.setScale(SCALE, ROUNDING);
    }

    public static boolean isPositive(BigDecimal amount) {
        return amount != null && amount.signum() > 0;
    }

    /** True if {@code a >= b}, comparing by value so 10.0 and 10.00 count as equal. */
    public static boolean isGreaterOrEqual(BigDecimal a, BigDecimal b) {
        return a.compareTo(b) >= 0;
    }

    /** Converts an annual percentage (e.g. 7.25) to a periodic decimal rate, e.g. monthly = 7.25 / 12 / 100. */
    public static BigDecimal periodicRate(BigDecimal annualPercent, int periodsPerYear) {
        return annualPercent
                .divide(BigDecimal.valueOf(100), CALC)
                .divide(BigDecimal.valueOf(periodsPerYear), CALC);
    }
}
