package com.vaultbank.transaction;

import com.vaultbank.account.Account;
import com.vaultbank.ledger.BankTransaction;
import com.vaultbank.ledger.LedgerEntry;
import com.vaultbank.ledger.TransactionType;
import com.vaultbank.transaction.dto.StatementEntryResponse;
import com.vaultbank.transaction.dto.TransactionResponse;
import java.math.BigDecimal;
import org.springframework.stereotype.Component;

/** Hand-written: the counterparty depends on which side of the transfer the statement belongs to. */
@Component
public class TransactionMapper {

    public TransactionResponse toResponse(BankTransaction t, BigDecimal accountBalanceAfter) {
        return new TransactionResponse(
                t.getReference(),
                t.getType(),
                t.getStatus(),
                t.getAmount(),
                t.getCurrency(),
                numberOf(t.getSourceAccount()),
                numberOf(t.getDestinationAccount()),
                t.getDescription(),
                t.isFlagged(),
                accountBalanceAfter,
                t.getCreatedAt());
    }

    public StatementEntryResponse toStatementEntry(LedgerEntry entry) {
        BankTransaction t = entry.getTransaction();
        Account account = entry.getAccount();
        return new StatementEntryResponse(
                entry.getId(),
                t.getReference(),
                t.getType(),
                t.getStatus(),
                entry.getDirection(),
                entry.getAmount(),
                entry.getBalanceAfter(),
                account.getAccountNumber(),
                counterparty(t, account),
                t.getDescription(),
                entry.getCreatedAt());
    }

    /** Deposits and withdrawals have no customer counterparty (the internal cash account is never shown). */
    private static String counterparty(BankTransaction t, Account statementAccount) {
        if (t.getType() != TransactionType.TRANSFER) {
            return null;
        }
        boolean isSourceSide = t.getSourceAccount() != null && t.getSourceAccount().getId().equals(statementAccount.getId());
        return isSourceSide ? numberOf(t.getDestinationAccount()) : numberOf(t.getSourceAccount());
    }

    private static String numberOf(Account account) {
        return account == null ? null : account.getAccountNumber();
    }
}
