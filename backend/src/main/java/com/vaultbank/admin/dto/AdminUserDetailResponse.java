package com.vaultbank.admin.dto;

import java.util.List;

public record AdminUserDetailResponse(
        AdminUserResponse user,
        List<AdminAccountResponse> accounts,
        long activeFixedDeposits,
        long runningLoans) {
}
