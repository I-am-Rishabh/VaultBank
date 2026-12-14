package com.vaultbank.loan;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "app.loans")
public record LoanProperties(
        @NotNull @DecimalMin("0.01") @DecimalMax("1.00") BigDecimal maxFoir,
        @NotNull @PositiveOrZero BigDecimal lateFee,
        @Min(1) @Max(28) int emiDayOfMonth) {
}
