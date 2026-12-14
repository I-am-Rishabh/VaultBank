package com.vaultbank.loan;

import com.vaultbank.common.util.MoneyUtils;
import com.vaultbank.credit.RiskBand;
import com.vaultbank.loan.EligibilityDecision.Outcome;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Credit policy as pure code: no repositories, no clock, no Spring calls. Every rule can be
 * unit-tested at its exact boundary.
 * <pre>
 *   band       score     decision        rate             max amount
 *   EXCELLENT  750-900   auto-approve    base             20 x monthly income
 *   GOOD       700-749   admin review    base + 1.00%     12 x monthly income
 *   FAIR       650-699   admin review    base + 2.50%      6 x monthly income
 *   POOR       300-649   auto-reject     -                -
 * </pre>
 * Plus FOIR (Fixed Obligation to Income Ratio): existing EMIs + the new EMI must be at most 50%
 * of monthly income. All failing rules are reported, not just the first.
 */
@Component
public class LoanEligibilityPolicy {

    public record Facts(int creditScore, BigDecimal monthlyIncome, BigDecimal existingEmis, BigDecimal baseRate,
                        BigDecimal amount, int tenureMonths) {
    }

    private record Terms(Outcome outcome, BigDecimal ratePremium, int incomeMultiple) {
    }

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private final BigDecimal maxFoir;

    public LoanEligibilityPolicy(LoanProperties properties) {
        this.maxFoir = properties.maxFoir();
    }

    public EligibilityDecision evaluate(Facts f) {
        RiskBand band = RiskBand.of(f.creditScore());
        Terms terms = termsFor(band);
        if (terms == null) {
            return new EligibilityDecision(Outcome.REJECT, band, null, null, null, MoneyUtils.zero(), List.of(
                    "Credit score %d is below the minimum of %d".formatted(f.creditScore(), RiskBand.FAIR.minScore())));
        }

        BigDecimal rate = f.baseRate().add(terms.ratePremium()).setScale(2, RoundingMode.HALF_EVEN);
        BigDecimal emi = LoanCalculator.emi(f.amount(), rate, f.tenureMonths());
        BigDecimal maxAmount = MoneyUtils.normalize(f.monthlyIncome().multiply(BigDecimal.valueOf(terms.incomeMultiple())));

        List<String> reasons = new ArrayList<>();
        BigDecimal foir = null;
        if (f.monthlyIncome().signum() <= 0) {
            reasons.add("No monthly income on record");
        } else {
            foir = f.existingEmis().add(emi).divide(f.monthlyIncome(), 4, RoundingMode.HALF_EVEN);
            if (f.amount().compareTo(maxAmount) > 0) {
                reasons.add("Requested INR %s exceeds the maximum of INR %s (%d x monthly income) for credit band %s"
                        .formatted(f.amount(), maxAmount, terms.incomeMultiple(), band));
            }
            if (foir.compareTo(maxFoir) > 0) {
                reasons.add("EMIs would take %s%% of monthly income (existing INR %s + new INR %s); the maximum is %s%%"
                        .formatted(percent(foir), f.existingEmis(), emi, percent(maxFoir)));
            }
        }
        Outcome outcome = reasons.isEmpty() ? terms.outcome() : Outcome.REJECT;
        if (outcome == Outcome.MANUAL_REVIEW) {
            reasons.add("Credit band %s requires review by a loan officer".formatted(band));
        }
        return new EligibilityDecision(outcome, band, rate, emi, foir, maxAmount, List.copyOf(reasons));
    }

    private static Terms termsFor(RiskBand band) {
        return switch (band) {
            case EXCELLENT -> new Terms(Outcome.AUTO_APPROVE, new BigDecimal("0.00"), 20);
            case GOOD -> new Terms(Outcome.MANUAL_REVIEW, new BigDecimal("1.00"), 12);
            case FAIR -> new Terms(Outcome.MANUAL_REVIEW, new BigDecimal("2.50"), 6);
            case POOR -> null;
        };
    }

    private static String percent(BigDecimal ratio) {
        return ratio.multiply(HUNDRED).setScale(1, RoundingMode.HALF_EVEN).toPlainString();
    }
}
