package com.vaultbank.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;

public record RegisterRequest(

        @Schema(example = "Rahul Sharma")
        @NotBlank
        @Size(min = 2, max = 100)
        @Pattern(regexp = "^[A-Za-z][A-Za-z .'-]*$", message = "may contain only letters, spaces, dots, apostrophes and hyphens")
        String fullName,

        @Schema(example = "rahul@example.com")
        @NotBlank
        @Email
        @Size(max = 255)
        String email,

        @Schema(example = "9876543210")
        @NotBlank
        @Pattern(regexp = "^[6-9]\\d{9}$", message = "must be a valid 10-digit Indian mobile number")
        String phone,

        @Schema(example = "ABCDE1234F", description = "Indian PAN; case-insensitive, stored upper-case")
        @NotBlank
        @Pattern(regexp = "^[A-Za-z]{5}[0-9]{4}[A-Za-z]$", message = "must be a valid PAN, e.g. ABCDE1234F")
        String pan,

        @Schema(example = "1990-05-20")
        @NotNull
        @Past
        LocalDate dateOfBirth,

        @Schema(example = "85000.00")
        @NotNull
        @PositiveOrZero
        @Digits(integer = 17, fraction = 2)
        BigDecimal monthlyIncome,

        /*
         * Printable ASCII only, so 72 characters is exactly 72 bytes: BCrypt silently ignores (and
         * Spring Security 6.3+ rejects) bytes beyond 72, so an unbounded length would be a trap.
         */
        @Schema(example = "Str0ng@Pass")
        @NotBlank
        @Size(min = 8, max = 72)
        @Pattern(regexp = "^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d)(?=.*[^A-Za-z0-9])[\\x20-\\x7E]+$",
                message = "must contain upper- and lower-case letters, a digit and a special character")
        String password) {

    /** Keeps the password out of logs if the request is ever logged. */
    @Override
    public String toString() {
        return "RegisterRequest[fullName=%s, email=%s, phone=%s, pan=%s, dateOfBirth=%s, monthlyIncome=%s, password=****]"
                .formatted(fullName, email, phone, pan, dateOfBirth, monthlyIncome);
    }
}
