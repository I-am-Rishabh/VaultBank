package com.vaultbank.transaction.dto;

import com.vaultbank.ledger.EntryDirection;
import com.vaultbank.ledger.TransactionStatus;
import com.vaultbank.ledger.TransactionType;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** One line of an account statement, seen from that account: DEBIT = money out, CREDIT = money in. */
public record StatementEntryResponse(
        Long entryId,
        UUID transactionReference,
        TransactionType type,
        TransactionStatus status,
        EntryDirection direction,
        BigDecimal amount,
        BigDecimal balanceAfter,
        String accountNumber,
        String counterpartyAccountNumber,
        String description,
        Instant createdAt) {
}
