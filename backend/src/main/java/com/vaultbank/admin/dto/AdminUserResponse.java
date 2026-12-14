package com.vaultbank.admin.dto;

import com.vaultbank.user.Role;
import java.math.BigDecimal;
import java.time.Instant;

/** Back-office view of a user. The PAN stays masked: admins need to recognise it, not copy it. */
public record AdminUserResponse(
        Long id,
        String fullName,
        String email,
        String phone,
        String maskedPan,
        Role role,
        boolean enabled,
        boolean seniorCitizen,
        BigDecimal monthlyIncome,
        Instant memberSince) {
}
