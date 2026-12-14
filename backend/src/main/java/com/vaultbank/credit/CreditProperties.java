package com.vaultbank.credit;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "app.credit")
public record CreditProperties(@Min(0) @Max(600) int missedPaymentPenalty) {
}
