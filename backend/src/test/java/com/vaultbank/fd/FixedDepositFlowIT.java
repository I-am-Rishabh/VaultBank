package com.vaultbank.fd;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.vaultbank.AbstractIntegrationTest;
import com.vaultbank.TestData;
import com.vaultbank.account.AccountType;
import com.vaultbank.account.dto.AccountResponse;
import com.vaultbank.account.dto.OpenAccountRequest;
import com.vaultbank.auth.dto.AuthResponse;
import com.vaultbank.auth.dto.LoginRequest;
import com.vaultbank.common.web.ClientInfo;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/** The FD lifecycle over HTTP against PostgreSQL: quote, open, idempotency, maturity, renewal, premature closure. */
class FixedDepositFlowIT extends AbstractIntegrationTest {

    @Autowired
    private FdMaturityJob maturityJob;

    @Autowired
    private Clock clock;

    @AfterEach
    void ledgerReconciles() {
        assertLedgerIsConsistent(); // includes: INT-FD balance == principal of ACTIVE FDs
    }

    // ---------- helpers ----------

    private ResultActions openFd(Customer c, Long accountId, String amount, int months, String mode, String key)
            throws Exception {
        return mvc.perform(post("/api/v1/fds")
                .header(HttpHeaders.AUTHORIZATION, c.bearer())
                .header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"sourceAccountId":%d,"amount":%s,"tenureMonths":%d,"payoutMode":"%s"}
                        """.formatted(accountId, amount, months, mode)));
    }

    private String openFdOk(Customer c, Long accountId, String amount, int months, String mode) throws Exception {
        return openFd(c, accountId, amount, months, mode, UUID.randomUUID().toString())
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
    }

    private ResultActions getAs(Customer c, String url) throws Exception {
        return mvc.perform(get(url).header(HttpHeaders.AUTHORIZATION, c.bearer()));
    }

    private Customer fundedCustomer(AccountResponse[] holder, String amount) {
        Customer c = newCustomer();
        holder[0] = openSavings(c);
        deposit(c, holder[0], amount);
        return c;
    }

    private String fdStatus(String fdNumber) {
        return jdbc.queryForObject("SELECT status FROM fixed_deposits WHERE fd_number = ?", String.class, fdNumber);
    }

    // ---------- rates & quote ----------

    @Test
    void ratesAndQuoteIncludingSeniorCitizenBonus() throws Exception {
        Customer regular = newCustomer();
        getAs(regular, "/api/v1/fds/rates")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(4))
                .andExpect(jsonPath("$[1].minTenureMonths").value(12))
                .andExpect(jsonPath("$[1].annualRate").value(7.0))
                .andExpect(jsonPath("$[1].seniorCitizenRate").value(7.5));

        getAs(regular, "/api/v1/fds/quote?amount=100000&tenureMonths=12")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.annualRate").value(7.0))
                .andExpect(jsonPath("$.maturityAmount").value(107185.90))
                .andExpect(jsonPath("$.interestEarned").value(7185.90));

        AuthResponse senior = authService.register(TestData.randomRegistration(LocalDate.now().minusYears(65)), ClientInfo.unknown());
        mvc.perform(get("/api/v1/fds/quote?amount=100000&tenureMonths=12")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + senior.accessToken()))
                .andExpect(jsonPath("$.seniorCitizenBonus").value(0.5))
                .andExpect(jsonPath("$.annualRate").value(7.5));

        getAs(regular, "/api/v1/fds/quote?amount=999&tenureMonths=12").andExpect(status().isBadRequest());
        getAs(regular, "/api/v1/fds/quote?amount=5000&tenureMonths=61").andExpect(status().isBadRequest());
    }

    // ---------- open ----------

    @Test
    void openingMovesMoneyThroughLedgerAndIsIdempotent() throws Exception {
        AccountResponse[] acc = new AccountResponse[1];
        Customer c = fundedCustomer(acc, "200000.00");
        String key = UUID.randomUUID().toString();

        String first = openFd(c, acc[0].id(), "100000.00", 12, "PAYOUT", key)
                .andExpect(status().isCreated())
                .andExpect(header().string("Idempotent-Replayed", "false"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.fdNumber").value(org.hamcrest.Matchers.matchesPattern("FD\\d{8}")))
                .andExpect(jsonPath("$.maturityAmount").value(107185.90))
                .andExpect(jsonPath("$.linkedAccountNumber").value(acc[0].accountNumber()))
                .andReturn().getResponse().getContentAsString();
        String replay = openFd(c, acc[0].id(), "100000.00", 12, "PAYOUT", key)
                .andExpect(header().string("Idempotent-Replayed", "true"))
                .andReturn().getResponse().getContentAsString();

        assertThat((String) JsonPath.read(replay, "$.fdNumber")).isEqualTo(JsonPath.read(first, "$.fdNumber"));
        assertThat(balanceOf(acc[0].id())).isEqualByComparingTo("100000.00");
        getAs(c, "/api/v1/transactions?type=FD_OPEN")
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].direction").value("DEBIT"));
    }

    @Test
    void openingEnforcesProductRules() throws Exception {
        AccountResponse[] acc = new AccountResponse[1];
        Customer c = fundedCustomer(acc, "5000.00");
        AccountResponse current = accountService.open(c.id(), new OpenAccountRequest(AccountType.CURRENT));

        openFd(c, acc[0].id(), "999.99", 12, "PAYOUT", UUID.randomUUID().toString())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].message").value("minimum FD amount is 1000.00"));
        openFd(c, acc[0].id(), "1000.00", 5, "PAYOUT", UUID.randomUUID().toString()).andExpect(status().isBadRequest());
        openFd(c, current.id(), "1000.00", 12, "PAYOUT", UUID.randomUUID().toString())
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.message").value("Fixed deposits can only be funded from a savings account"));
        openFd(c, acc[0].id(), "5000.01", 12, "PAYOUT", UUID.randomUUID().toString())
                .andExpect(status().isUnprocessableContent());
        assertThat(balanceOf(acc[0].id())).isEqualByComparingTo("5000.00");
    }

    // ---------- maturity ----------

    @Test
    void maturityPaysPrincipalPlusInterestExactlyOnce() throws Exception {
        AccountResponse[] acc = new AccountResponse[1];
        Customer c = fundedCustomer(acc, "100000.00");
        String json = openFdOk(c, acc[0].id(), "100000.00", 12, "PAYOUT");
        String fdNumber = JsonPath.read(json, "$.fdNumber");
        LocalDate maturity = LocalDate.parse(JsonPath.read(json, "$.maturityDate"));

        maturityJob.run(maturity.minusDays(1));
        assertThat(fdStatus(fdNumber)).as("not due the day before").isEqualTo("ACTIVE");

        FdMaturityJob.RunResult result = maturityJob.run(maturity);
        assertThat(result.paidOut()).isPositive();
        assertThat(fdStatus(fdNumber)).isEqualTo("MATURED");
        assertThat(balanceOf(acc[0].id())).isEqualByComparingTo("107185.90");

        maturityJob.run(maturity); // the job is idempotent: nothing is paid twice
        assertThat(balanceOf(acc[0].id())).isEqualByComparingTo("107185.90");
        getAs(c, "/api/v1/transactions?type=FD_MATURITY_PAYOUT")
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].amount").value(107185.90));
    }

    @Test
    void autoRenewRollsPrincipalAndInterestIntoNewDeposit() throws Exception {
        AccountResponse[] acc = new AccountResponse[1];
        Customer c = fundedCustomer(acc, "50000.00");
        String json = openFdOk(c, acc[0].id(), "50000.00", 12, "AUTO_RENEW");
        String fdNumber = JsonPath.read(json, "$.fdNumber");
        LocalDate maturity = LocalDate.parse(JsonPath.read(json, "$.maturityDate"));

        maturityJob.run(maturity.plusDays(3)); // a late run must not lose the days in between

        assertThat(fdStatus(fdNumber)).isEqualTo("RENEWED");
        assertThat(balanceOf(acc[0].id())).as("nothing paid out").isEqualByComparingTo("0.00");
        getAs(c, "/api/v1/fds?status=ACTIVE")
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].principal").value(53592.95))
                .andExpect(jsonPath("$.content[0].startDate").value(maturity.toString()))
                .andExpect(jsonPath("$.content[0].renewedFromFdNumber").value(fdNumber))
                .andExpect(jsonPath("$.content[0].payoutMode").value("AUTO_RENEW"));
    }

    // ---------- premature withdrawal ----------

    @Test
    void prematureWithdrawalPaysReducedInterestForTimeHeld() throws Exception {
        AccountResponse[] acc = new AccountResponse[1];
        Customer c = fundedCustomer(acc, "100000.00");
        String json = openFdOk(c, acc[0].id(), "100000.00", 12, "PAYOUT");
        Integer fdId = JsonPath.read(json, "$.id");

        // Pretend the FD was opened 6 months ago (test-only SQL; the ledger is not touched)
        jdbc.update("""
                UPDATE fixed_deposits SET start_date = (start_date - INTERVAL '6 months')::date,
                                          maturity_date = (maturity_date - INTERVAL '6 months')::date
                WHERE id = ?""", fdId);
        LocalDate start = jdbc.queryForObject("SELECT start_date FROM fixed_deposits WHERE id = ?", LocalDate.class, fdId);
        LocalDate today = LocalDate.now(clock);
        BigDecimal expectedPayout = FdCalculator.valueAfterHolding(new BigDecimal("100000.00"), new BigDecimal("6.00"), start, today);

        getAs(c, "/api/v1/fds/" + fdId + "/withdrawal-quote")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bookedRate").value(7.0))
                .andExpect(jsonPath("$.effectiveRate").value(6.0))
                .andExpect(jsonPath("$.payoutAmount").value(expectedPayout.doubleValue()));

        mvc.perform(post("/api/v1/fds/" + fdId + "/withdraw")
                        .header(HttpHeaders.AUTHORIZATION, c.bearer()).header("Idempotency-Key", UUID.randomUUID().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PREMATURELY_CLOSED"))
                .andExpect(jsonPath("$.amountPaid").value(expectedPayout.doubleValue()));
        assertThat(balanceOf(acc[0].id())).isEqualByComparingTo(expectedPayout);
        assertThat(expectedPayout).isGreaterThan(new BigDecimal("102900")).isLessThan(new BigDecimal("103100"));

        mvc.perform(post("/api/v1/fds/" + fdId + "/withdraw")
                        .header(HttpHeaders.AUTHORIZATION, c.bearer()).header("Idempotency-Key", UUID.randomUUID().toString()))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("already PREMATURELY_CLOSED")));
    }

    @Test
    void withdrawalOnOpeningDayReturnsPrincipalOnly() throws Exception {
        AccountResponse[] acc = new AccountResponse[1];
        Customer c = fundedCustomer(acc, "10000.00");
        Integer fdId = JsonPath.read(openFdOk(c, acc[0].id(), "10000.00", 6, "PAYOUT"), "$.id");

        mvc.perform(post("/api/v1/fds/" + fdId + "/withdraw")
                        .header(HttpHeaders.AUTHORIZATION, c.bearer()).header("Idempotency-Key", UUID.randomUUID().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.interestPaid").value(0.0));
        assertThat(balanceOf(acc[0].id())).isEqualByComparingTo("10000.00");
    }

    @Test
    void otherCustomersCannotSeeOrCloseMyFd() throws Exception {
        AccountResponse[] acc = new AccountResponse[1];
        Customer owner = fundedCustomer(acc, "10000.00");
        Integer fdId = JsonPath.read(openFdOk(owner, acc[0].id(), "10000.00", 12, "PAYOUT"), "$.id");
        Customer stranger = newCustomer();

        getAs(stranger, "/api/v1/fds/" + fdId).andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/fds/" + fdId + "/withdraw")
                        .header(HttpHeaders.AUTHORIZATION, stranger.bearer()).header("Idempotency-Key", "x1"))
                .andExpect(status().isNotFound());
    }

    // ---------- admin trigger ----------

    @Test
    void maturityRunIsAdminOnlyAndFutureDatesNeedDemoMode() throws Exception {
        Customer c = newCustomer();
        mvc.perform(post("/api/v1/admin/fds/maturity-run").header(HttpHeaders.AUTHORIZATION, c.bearer()))
                .andExpect(status().isForbidden());

        String admin = "Bearer " + authService.login(new LoginRequest("admin@vaultbank.com", "Admin@123"),
                ClientInfo.unknown()).accessToken();
        mvc.perform(post("/api/v1/admin/fds/maturity-run").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.businessDate").value(LocalDate.now(clock).toString()));
        mvc.perform(post("/api/v1/admin/fds/maturity-run?asOf=" + LocalDate.now(clock).plusYears(1))
                        .header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isBadRequest());
    }
}
