package com.vaultbank.fd.dto;

import com.vaultbank.fd.PayoutMode;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

public record OpenFdRequest(
        @Schema(example = "3", description = "One of your SAVINGS accounts; it funds the FD and receives the payout")
        @NotNull Long sourceAccountId,
        @Schema(example = "100000.00")
        @NotNull @DecimalMin(value = "1000.00", message = "minimum FD amount is 1000.00")
        @DecimalMax("10000000.00") @Digits(integer = 8, fraction = 2)
        BigDecimal amount,
        @Schema(example = "12")
        @NotNull @Min(6) @Max(60)
        Integer tenureMonths,
        @Schema(example = "PAYOUT")
        @NotNull PayoutMode payoutMode) {
}
