package com.vaultbank.loan;

import com.vaultbank.common.util.MoneyUtils;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

/**
 * Reducing-balance EMI maths, BigDecimal throughout (34 significant digits, rounded to paise once per value).
 * <pre>
 *   EMI = P * r * (1 + r)^n / ((1 + r)^n - 1)      r = annual% / 12 / 100, n = months
 * </pre>
 * Each month: interest = round(opening balance * r), principal = EMI - interest.
 * Rounding each month leaves a few paise of drift, so the LAST installment repays exactly the
 * remaining balance: the schedule always ends at 0.00 and the principal parts sum to P exactly.
 */
public final class LoanCalculator {

    private LoanCalculator() {
    }

    public static BigDecimal emi(BigDecimal principal, BigDecimal annualRate, int months) {
        requireValid(principal, months);
        if (annualRate.signum() == 0) {
            return principal.divide(BigDecimal.valueOf(months), MoneyUtils.SCALE, MoneyUtils.ROUNDING);
        }
        BigDecimal r = MoneyUtils.periodicRate(annualRate, 12);
        BigDecimal growth = BigDecimal.ONE.add(r).pow(months, MoneyUtils.CALC);
        BigDecimal emi = principal.multiply(r, MoneyUtils.CALC).multiply(growth, MoneyUtils.CALC)
                .divide(growth.subtract(BigDecimal.ONE), MoneyUtils.CALC);
        return MoneyUtils.normalize(emi);
    }

    public static List<ScheduledInstallment> schedule(BigDecimal principal, BigDecimal annualRate, int months,
                                                      LocalDate disbursedOn, int emiDayOfMonth) {
        BigDecimal emi = emi(principal, annualRate, months);
        BigDecimal r = MoneyUtils.periodicRate(annualRate, 12);
        BigDecimal balance = MoneyUtils.normalize(principal);
        List<ScheduledInstallment> rows = new ArrayList<>(months);
        for (int k = 1; k <= months; k++) {
            BigDecimal interest = MoneyUtils.normalize(balance.multiply(r, MoneyUtils.CALC));
            BigDecimal principalPart = k == months ? balance : emi.subtract(interest);
            balance = balance.subtract(principalPart);
            rows.add(new ScheduledInstallment(k, dueDate(disbursedOn, k, emiDayOfMonth),
                    principalPart.add(interest), principalPart, interest, balance));
        }
        return rows;
    }

    /** k-th EMI date: the EMI day of the k-th month after disbursal (clamped for short months). */
    public static LocalDate dueDate(LocalDate disbursedOn, int k, int emiDayOfMonth) {
        YearMonth month = YearMonth.from(disbursedOn).plusMonths(k);
        return month.atDay(Math.min(emiDayOfMonth, month.lengthOfMonth()));
    }

    public static BigDecimal totalInterest(List<ScheduledInstallment> schedule) {
        return schedule.stream().map(ScheduledInstallment::interest).reduce(MoneyUtils.zero(), BigDecimal::add);
    }

    private static void requireValid(BigDecimal principal, int months) {
        if (!MoneyUtils.isPositive(principal) || months <= 0) {
            throw new IllegalArgumentException("Principal and tenure must be positive");
        }
    }
}
