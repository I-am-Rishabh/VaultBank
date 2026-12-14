package com.vaultbank.transaction.dto;

import com.vaultbank.ledger.TransactionStatus;
import com.vaultbank.ledger.TransactionType;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Result of a money movement. {@code accountBalanceAfter} is the balance of the caller's
 * account (target of a deposit, source of a withdrawal or transfer) right after the posting.
 */
public record TransactionResponse(
        UUID reference,
        TransactionType type,
        TransactionStatus status,
        BigDecimal amount,
        String currency,
        String sourceAccountNumber,
        String destinationAccountNumber,
        String description,
        boolean flaggedForReview,
        BigDecimal accountBalanceAfter,
        Instant createdAt) {
}
