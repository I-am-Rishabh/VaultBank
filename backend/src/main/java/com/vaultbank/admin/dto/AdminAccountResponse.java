package com.vaultbank.admin.dto;

import com.vaultbank.account.AccountStatus;
import com.vaultbank.account.AccountType;
import java.math.BigDecimal;
import java.time.Instant;

/** owner* fields are null for internal bank accounts. */
public record AdminAccountResponse(
        Long id,
        String accountNumber,
        AccountType type,
        AccountStatus status,
        BigDecimal balance,
        String currency,
        Instant openedAt,
        Long ownerId,
        String ownerName,
        String ownerEmail) {
}
