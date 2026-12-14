package com.vaultbank.transaction;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** Transfer risk limits, configurable per environment without code changes. */
@Validated
@ConfigurationProperties(prefix = "app.transactions")
public record TransactionProperties(
        @NotNull @Positive BigDecimal dailyTransferLimit,
        @NotNull @Positive BigDecimal reviewThreshold) {
}
