package com.vaultbank.loan;

import com.vaultbank.credit.RiskBand;
import java.math.BigDecimal;
import java.util.List;

/**
 * The policy's verdict with everything needed to explain it. annualRate and emi are null only
 * when the score alone rules the applicant out (no offer can be priced).
 */
public record EligibilityDecision(
        Outcome outcome,
        RiskBand band,
        BigDecimal annualRate,
        BigDecimal emi,
        BigDecimal foir,
        BigDecimal maxEligibleAmount,
        List<String> reasons) {

    public enum Outcome { AUTO_APPROVE, MANUAL_REVIEW, REJECT }

    public boolean isRejected() {
        return outcome == Outcome.REJECT;
    }

    public String reasonText() {
        return reasons.isEmpty() ? null : String.join("; ", reasons);
    }
}
