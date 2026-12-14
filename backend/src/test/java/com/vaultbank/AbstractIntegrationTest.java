package com.vaultbank;

import static org.assertj.core.api.Assertions.assertThat;

import com.vaultbank.account.AccountService;
import com.vaultbank.account.AccountType;
import com.vaultbank.account.dto.AccountResponse;
import com.vaultbank.account.dto.OpenAccountRequest;
import com.vaultbank.auth.AuthService;
import com.vaultbank.auth.dto.AuthResponse;
import com.vaultbank.auth.dto.LoginRequest;
import com.vaultbank.auth.dto.RegisterRequest;
import com.vaultbank.common.web.ClientInfo;
import com.vaultbank.transaction.TransactionService;
import com.vaultbank.transaction.dto.DepositRequest;
import java.math.BigDecimal;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Base for full-stack integration tests. Every subclass shares the same annotations, so Spring
 * caches ONE application context and ONE Postgres container for the whole test run.
 * Tests create their own uniquely named data instead of truncating tables, so they are
 * independent of each other and of execution order.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
public abstract class AbstractIntegrationTest {

    @Autowired
    protected MockMvc mvc;

    @Autowired
    protected JdbcTemplate jdbc;

    @Autowired
    protected AuthService authService;

    @Autowired
    protected AccountService accountService;

    @Autowired
    protected TransactionService transactionService;

    /** A registered customer plus a valid access token for HTTP calls. */
    protected record Customer(Long id, String email, String accessToken) {
        public String bearer() {
            return "Bearer " + accessToken;
        }
    }

    protected Customer newCustomer() {
        return newCustomer(TestData.randomRegistration());
    }

    protected Customer newCustomer(RegisterRequest registration) {
        AuthResponse response = authService.register(registration, ClientInfo.unknown());
        return new Customer(response.user().id(), response.user().email(), response.accessToken());
    }

    protected String adminBearer() {
        return "Bearer " + authService.login(new LoginRequest("admin@vaultbank.com", "Admin@123"), ClientInfo.unknown())
                .accessToken();
    }

    protected AccountResponse openSavings(Customer customer) {
        return accountService.open(customer.id(), new OpenAccountRequest(AccountType.SAVINGS));
    }

    protected void deposit(Customer customer, AccountResponse account, String amount) {
        transactionService.deposit(customer.id(),
                new DepositRequest(account.id(), new BigDecimal(amount), "test funding"), UUID.randomUUID().toString());
    }

    protected BigDecimal balanceOf(Long accountId) {
        return jdbc.queryForObject("SELECT balance FROM accounts WHERE id = ?", BigDecimal.class, accountId);
    }

    protected Long adminId() {
        return jdbc.queryForObject("SELECT id FROM users WHERE email = 'admin@vaultbank.com'", Long.class);
    }

    /**
     * The core invariants of the double-entry ledger, checked across the WHOLE database:
     * <ol>
     *   <li>every account's stored balance equals CREDITS - DEBITS of its ledger entries</li>
     *   <li>every transaction's entries balance (debits = credits)</li>
     *   <li>trial balance: all account balances sum to exactly zero</li>
     *   <li>no customer account is negative</li>
     *   <li>INT-FD holds the principal of active FDs; INT-LOAN mirrors outstanding loan principal</li>
     * </ol>
     */
    protected void assertLedgerIsConsistent() {
        Integer drifted = jdbc.queryForObject("""
                SELECT count(*) FROM accounts a
                LEFT JOIN (SELECT account_id,
                                  SUM(CASE WHEN direction = 'CREDIT' THEN amount ELSE -amount END) AS net
                           FROM ledger_entries GROUP BY account_id) l ON l.account_id = a.id
                WHERE a.balance <> COALESCE(l.net, 0)""", Integer.class);
        Integer unbalanced = jdbc.queryForObject("""
                SELECT count(*) FROM (
                    SELECT transaction_id FROM ledger_entries GROUP BY transaction_id
                    HAVING SUM(CASE WHEN direction = 'DEBIT' THEN amount ELSE -amount END) <> 0) x""", Integer.class);
        BigDecimal trialBalance = jdbc.queryForObject("SELECT COALESCE(SUM(balance), 0) FROM accounts", BigDecimal.class);
        Integer negative = jdbc.queryForObject(
                "SELECT count(*) FROM accounts WHERE account_type <> 'INTERNAL' AND balance < 0", Integer.class);

        assertThat(drifted).as("accounts whose balance differs from their ledger sum").isZero();
        assertThat(unbalanced).as("transactions whose debits != credits").isZero();
        assertThat(trialBalance).as("sum of all account balances").isEqualByComparingTo("0");
        assertThat(negative).as("customer accounts with a negative balance").isZero();

        // 5. the FD pool holds exactly the principal of the deposits still running
        BigDecimal poolDrift = jdbc.queryForObject("""
                SELECT (SELECT balance FROM accounts WHERE account_number = 'INT-FD')
                     - (SELECT COALESCE(SUM(principal), 0) FROM fixed_deposits WHERE status = 'ACTIVE')""",
                BigDecimal.class);
        assertThat(poolDrift).as("INT-FD balance minus active FD principal").isEqualByComparingTo("0");

        // 6. the loan receivable mirrors exactly the principal still owed on running loans
        BigDecimal receivableDrift = jdbc.queryForObject("""
                SELECT (SELECT balance FROM accounts WHERE account_number = 'INT-LOAN')
                     + (SELECT COALESCE(SUM(outstanding_principal), 0) FROM loans WHERE status IN ('DISBURSED', 'OVERDUE'))""",
                BigDecimal.class);
        assertThat(receivableDrift).as("INT-LOAN balance plus outstanding loan principal").isEqualByComparingTo("0");

        // 7. a loan's outstanding principal equals the principal parts of its unpaid installments
        Integer loanDrift = jdbc.queryForObject("""
                SELECT count(*) FROM loans l
                WHERE l.status IN ('DISBURSED', 'OVERDUE', 'CLOSED') AND l.outstanding_principal <>
                      (SELECT COALESCE(SUM(principal_component), 0) FROM loan_installments i
                       WHERE i.loan_id = l.id AND i.status <> 'PAID')""", Integer.class);
        assertThat(loanDrift).as("loans whose outstanding principal differs from their unpaid schedule").isZero();
    }
}
