package com.vaultbank.ledger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.vaultbank.AbstractIntegrationTest;
import com.vaultbank.account.dto.AccountResponse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Defence in depth: even raw SQL that bypasses every Java check cannot corrupt the ledger.
 * These are the guarantees to point at when asked "what if there's a bug in the service layer?"
 */
class LedgerDatabaseGuardsIT extends AbstractIntegrationTest {

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Test
    void ledgerEntriesAreAppendOnly() {
        Customer c = newCustomer();
        deposit(c, openSavings(c), "100.00");
        Long entryId = jdbc.queryForObject("SELECT max(id) FROM ledger_entries", Long.class);

        assertThatThrownBy(() -> jdbc.update("UPDATE ledger_entries SET amount = 1000000 WHERE id = ?", entryId))
                .hasMessageContaining("append-only");
        assertThatThrownBy(() -> jdbc.update("DELETE FROM ledger_entries WHERE id = ?", entryId))
                .hasMessageContaining("append-only");
        assertThatThrownBy(() -> jdbc.execute("TRUNCATE ledger_entries CASCADE"))
                .hasMessageContaining("append-only");
    }

    @Test
    void unbalancedJournalCannotBeCommitted() {
        Long cashId = jdbc.queryForObject("SELECT id FROM accounts WHERE account_number = 'INT-CASH'", Long.class);
        Long before = jdbc.queryForObject("SELECT count(*) FROM ledger_entries", Long.class);

        // A one-legged "journal": money appears from nowhere. The deferred trigger fires at COMMIT.
        assertThatThrownBy(() -> transactionTemplate.executeWithoutResult(status -> {
            Long txnId = jdbc.queryForObject("""
                    INSERT INTO transactions (reference, transaction_type, status, amount)
                    VALUES (gen_random_uuid(), 'DEPOSIT', 'COMPLETED', 10) RETURNING id""", Long.class);
            jdbc.update("""
                    INSERT INTO ledger_entries (transaction_id, account_id, direction, amount, balance_after)
                    VALUES (?, ?, 'DEBIT', 10, 0)""", txnId, cashId);
        })).rootCause().hasMessageContaining("Unbalanced ledger");

        assertThat(jdbc.queryForObject("SELECT count(*) FROM ledger_entries", Long.class)).isEqualTo(before);
    }

    @Test
    void customerBalanceCannotGoNegativeEvenWithRawSql() {
        Customer c = newCustomer();
        AccountResponse account = openSavings(c);

        assertThatThrownBy(() -> jdbc.update("UPDATE accounts SET balance = -0.01 WHERE id = ?", account.id()))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_accounts_no_overdraft");
    }
}
