package com.vaultbank.transaction.dto;

import com.vaultbank.account.ValidAccountNumber;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/** The source is one of the caller's account ids; the destination is any customer's account number. */
public record TransferRequest(
        @Schema(example = "3") @NotNull Long fromAccountId,
        @Schema(example = "10000000017", description = "Beneficiary account number (11 digits, Luhn-checked)")
        @NotBlank @ValidAccountNumber
        String toAccountNumber,
        @Schema(example = "1500.00")
        @NotNull @DecimalMin("0.01") @DecimalMax("10000000.00") @Digits(integer = 8, fraction = 2)
        BigDecimal amount,
        @Schema(example = "Rent for June") @Size(max = 140) String description) {
}
