package com.vaultbank.fd.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

public record FdRateUpdateRequest(
        @Schema(example = "7.10")
        @NotNull @DecimalMin("0.01") @DecimalMax("19.99") @Digits(integer = 2, fraction = 2)
        BigDecimal annualRate) {
}
