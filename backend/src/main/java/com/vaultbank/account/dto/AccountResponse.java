package com.vaultbank.account.dto;

import com.vaultbank.account.AccountStatus;
import com.vaultbank.account.AccountType;
import java.math.BigDecimal;
import java.time.Instant;

public record AccountResponse(
        Long id,
        String accountNumber,
        AccountType type,
        AccountStatus status,
        BigDecimal balance,
        String currency,
        Instant openedAt) {
}
