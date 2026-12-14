package com.vaultbank.account.dto;

import com.vaultbank.account.AccountType;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

public record OpenAccountRequest(
        @Schema(example = "SAVINGS", allowableValues = {"SAVINGS", "CURRENT"})
        @NotNull
        AccountType type) {
}
