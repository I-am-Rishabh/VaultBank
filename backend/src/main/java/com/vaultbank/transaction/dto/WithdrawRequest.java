package com.vaultbank.transaction.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

public record WithdrawRequest(
        @Schema(example = "3") @NotNull Long accountId,
        @Schema(example = "2000.00")
        @NotNull @DecimalMin("0.01") @DecimalMax("10000000.00") @Digits(integer = 8, fraction = 2)
        BigDecimal amount,
        @Schema(example = "ATM withdrawal") @Size(max = 140) String description) {
}
