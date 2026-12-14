package com.vaultbank.fd;

import java.math.BigDecimal;

/** How a rate was derived: shown to the customer so the senior-citizen bonus is visible. */
public record RateBreakdown(BigDecimal baseRate, BigDecimal seniorCitizenBonus, BigDecimal annualRate) {

    public boolean seniorBonusApplied() {
        return seniorCitizenBonus.signum() > 0;
    }
}
