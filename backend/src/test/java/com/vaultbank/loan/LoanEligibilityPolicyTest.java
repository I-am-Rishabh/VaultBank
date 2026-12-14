package com.vaultbank.loan;

import static org.assertj.core.api.Assertions.assertThat;

import com.vaultbank.credit.RiskBand;
import com.vaultbank.loan.EligibilityDecision.Outcome;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class LoanEligibilityPolicyTest {

    private static final BigDecimal INCOME = new BigDecimal("100000.00");
    private final LoanEligibilityPolicy policy =
            new LoanEligibilityPolicy(new LoanProperties(new BigDecimal("0.50"), new BigDecimal("500.00"), 5));

    private EligibilityDecision evaluate(int score, String amount, int months, String existingEmis) {
        return policy.evaluate(new LoanEligibilityPolicy.Facts(score, INCOME, new BigDecimal(existingEmis),
                new BigDecimal("11.00"), new BigDecimal(amount), months));
    }

    @ParameterizedTest(name = "score {0} -> {1} {2} at {3}%")
    @CsvSource({
            "900, EXCELLENT, AUTO_APPROVE, 11.00",
            "750, EXCELLENT, AUTO_APPROVE, 11.00",
            "749, GOOD, MANUAL_REVIEW, 12.00",
            "700, GOOD, MANUAL_REVIEW, 12.00",
            "699, FAIR, MANUAL_REVIEW, 13.50",
            "650, FAIR, MANUAL_REVIEW, 13.50"
    })
    void bandBoundariesDecideOutcomeAndRate(int score, RiskBand band, Outcome outcome, String rate) {
        EligibilityDecision d = evaluate(score, "100000", 24, "0");
        assertThat(d.band()).isEqualTo(band);
        assertThat(d.outcome()).isEqualTo(outcome);
        assertThat(d.annualRate()).isEqualByComparingTo(rate);
        assertThat(d.emi()).isPositive();
    }

    @ParameterizedTest
    @CsvSource({"649", "300"})
    void belowSixFiftyIsRejectedWithoutAnOffer(int score) {
        EligibilityDecision d = evaluate(score, "100000", 24, "0");
        assertThat(d.outcome()).isEqualTo(Outcome.REJECT);
        assertThat(d.band()).isEqualTo(RiskBand.POOR);
        assertThat(d.annualRate()).isNull();
        assertThat(d.emi()).isNull();
        assertThat(d.reasons()).singleElement().asString().contains("below the minimum of 650");
    }

    @ParameterizedTest(name = "score {0}: max {1} x income")
    @CsvSource({"800, 20", "720, 12", "660, 6"})
    void incomeMultipleCapsTheAmountPerBand(int score, int multiple) {
        BigDecimal max = INCOME.multiply(BigDecimal.valueOf(multiple));
        // long tenure keeps FOIR low, so only the amount rule is under test
        assertThat(evaluate(score, max.toPlainString(), 360, "0").isRejected()).isFalse();
        EligibilityDecision over = evaluate(score, max.add(BigDecimal.ONE).toPlainString(), 360, "0");
        assertThat(over.isRejected()).isTrue();
        assertThat(over.maxEligibleAmount()).isEqualByComparingTo(max);
        assertThat(over.reasons()).anySatisfy(r -> assertThat(r).contains(multiple + " x monthly income"));
    }

    @Test
    void foirAboveFiftyPercentIsRejectedEvenForExcellentScores() {
        // 15L over 12 months at 11% = EMI 1,32,572.49 against income 1,00,000
        EligibilityDecision d = evaluate(850, "1500000", 12, "0");
        assertThat(d.outcome()).isEqualTo(Outcome.REJECT);
        assertThat(d.foir()).isEqualByComparingTo("1.3257");
        assertThat(d.reasons()).anySatisfy(r -> assertThat(r).contains("the maximum is 50.0%"));
    }

    @Test
    void existingEmisCountTowardFoir() {
        // 3L/12m/11% = 26,514.50 alone is fine; with 25,000 of existing EMIs it is 51.5%
        assertThat(evaluate(800, "300000", 12, "0").outcome()).isEqualTo(Outcome.AUTO_APPROVE);
        EligibilityDecision d = evaluate(800, "300000", 12, "25000");
        assertThat(d.isRejected()).isTrue();
        assertThat(d.foir()).isEqualByComparingTo("0.5151");
    }

    @Test
    void foirOfExactlyFiftyPercentIsAllowed() {
        // existing EMIs chosen so that existing + new EMI is exactly half of income
        BigDecimal emi = LoanCalculator.emi(new BigDecimal("100000"), new BigDecimal("11.00"), 12);
        String existing = new BigDecimal("50000.00").subtract(emi).toPlainString();
        EligibilityDecision d = evaluate(780, "100000", 12, existing);
        assertThat(d.foir()).isEqualByComparingTo("0.5000");
        assertThat(d.outcome()).isEqualTo(Outcome.AUTO_APPROVE);
    }

    @Test
    void allFailingRulesAreReported() {
        EligibilityDecision d = evaluate(660, "700000", 12, "0"); // over 6x income AND FOIR far above 50%
        assertThat(d.reasons()).hasSize(2);
    }

    @Test
    void reviewDecisionsExplainWhy() {
        assertThat(evaluate(720, "100000", 24, "0").reasons())
                .singleElement().asString().contains("requires review");
    }
}
