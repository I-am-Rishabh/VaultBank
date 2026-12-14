package com.vaultbank.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record LoginRequest(
        @Schema(example = "admin@vaultbank.com") @NotBlank @Size(max = 255) String email,
        @Schema(example = "Admin@123") @NotBlank @Size(max = 72) String password) {

    @Override
    public String toString() {
        return "LoginRequest[email=%s, password=****]".formatted(email);
    }
}
