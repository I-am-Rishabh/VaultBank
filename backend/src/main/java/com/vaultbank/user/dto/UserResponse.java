package com.vaultbank.user.dto;

import com.vaultbank.user.Role;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/** The public view of a user. The password hash and full PAN are never exposed. */
public record UserResponse(
        Long id,
        String fullName,
        String email,
        String phone,
        String maskedPan,
        LocalDate dateOfBirth,
        int age,
        boolean seniorCitizen,
        BigDecimal monthlyIncome,
        Role role,
        Instant memberSince) {
}
