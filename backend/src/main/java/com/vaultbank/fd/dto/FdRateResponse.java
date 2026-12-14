package com.vaultbank.fd.dto;

import java.math.BigDecimal;

public record FdRateResponse(
        Long id,
        int minTenureMonths,
        int maxTenureMonths,
        BigDecimal annualRate,
        BigDecimal seniorCitizenRate) {
}
