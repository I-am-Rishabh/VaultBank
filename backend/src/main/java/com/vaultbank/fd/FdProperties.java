package com.vaultbank.fd;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "app.fd")
public record FdProperties(
        @NotNull @PositiveOrZero BigDecimal seniorCitizenBonus,
        @NotNull @PositiveOrZero BigDecimal prematurePenalty) {
}
