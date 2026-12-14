package com.vaultbank.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.vaultbank.AbstractIntegrationTest;
import com.vaultbank.TestData;
import com.vaultbank.account.dto.AccountResponse;
import com.vaultbank.auth.dto.RegisterRequest;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Back-office endpoints over HTTP: access control, search, freeze, reviews, rate edits, user disable, stats. */
class AdminFlowIT extends AbstractIntegrationTest {

    private String admin;

    @BeforeEach
    void loginAdmin() {
        admin = adminBearer();
    }

    @AfterEach
    void ledgerReconciles() {
        assertLedgerIsConsistent();
    }

    // ---------- helpers ----------

    private ResultActions asAdmin(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.header(HttpHeaders.AUTHORIZATION, admin));
    }

    private ResultActions asAdminWithRemarks(MockHttpServletRequestBuilder request, String remarks) throws Exception {
        return asAdmin(request.contentType(MediaType.APPLICATION_JSON).content("{\"remarks\":\"" + remarks + "\"}"));
    }

    private ResultActions transfer(Customer c, Long fromId, String toNumber, String amount) throws Exception {
        return mvc.perform(post("/api/v1/transactions/transfer")
                .header(HttpHeaders.AUTHORIZATION, c.bearer())
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"fromAccountId":%d,"toAccountNumber":"%s","amount":%s}""".formatted(fromId, toNumber, amount)));
    }

    private ResultActions depositHttp(Customer c, Long accountId, String amount) throws Exception {
        return mvc.perform(post("/api/v1/transactions/deposit")
                .header(HttpHeaders.AUTHORIZATION, c.bearer())
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"accountId\":%d,\"amount\":%s}".formatted(accountId, amount)));
    }

    // ---------- access control ----------

    @ParameterizedTest
    @ValueSource(strings = {"/api/v1/admin/stats", "/api/v1/admin/users", "/api/v1/admin/accounts",
            "/api/v1/admin/audit-logs", "/api/v1/admin/transfers/pending", "/api/v1/admin/loans"})
    void adminEndpointsAreForAdminsOnly(String url) throws Exception {
        mvc.perform(get(url)).andExpect(status().isUnauthorized());
        mvc.perform(get(url).header(HttpHeaders.AUTHORIZATION, newCustomer().bearer())).andExpect(status().isForbidden());
        asAdmin(get(url)).andExpect(status().isOk());
    }

    // ---------- search ----------

    @Test
    void searchUsersByEmailPhonePanAndAccountsByNumberOrOwner() throws Exception {
        RegisterRequest reg = TestData.randomRegistration();
        Customer c = newCustomer(reg);
        AccountResponse account = openSavings(c);

        asAdmin(get("/api/v1/admin/users").param("q", reg.email().toUpperCase()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(c.id().intValue()))
                .andExpect(jsonPath("$.content[0].maskedPan").value(containsString("******")))
                .andExpect(jsonPath("$.content[0].enabled").value(true));
        asAdmin(get("/api/v1/admin/users").param("q", reg.pan().toLowerCase()))
                .andExpect(jsonPath("$.content[*].id").value(hasItem(c.id().intValue())));
        asAdmin(get("/api/v1/admin/users").param("q", reg.phone()))
                .andExpect(jsonPath("$.content[*].id").value(hasItem(c.id().intValue())));
        // a LIKE wildcard typed by the admin is a literal character, not "match everything"
        asAdmin(get("/api/v1/admin/users").param("q", "%")).andExpect(jsonPath("$.totalElements").value(0));

        asAdmin(get("/api/v1/admin/users/{id}", c.id()))
                .andExpect(jsonPath("$.accounts[0].accountNumber").value(account.accountNumber()))
                .andExpect(jsonPath("$.activeFixedDeposits").value(0));

        asAdmin(get("/api/v1/admin/accounts").param("q", account.accountNumber()))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].ownerEmail").value(reg.email()));
        asAdmin(get("/api/v1/admin/accounts").param("q", reg.email()))
                .andExpect(jsonPath("$.content[0].accountNumber").value(account.accountNumber()));
        asAdmin(get("/api/v1/admin/accounts").param("type", "INTERNAL").param("size", "50"))
                .andExpect(jsonPath("$.content[*].accountNumber").value(hasItem("INT-CASH")));
        asAdmin(get("/api/v1/admin/users").param("sort", "pan")).andExpect(status().isBadRequest());
    }

    // ---------- freeze ----------

    @Test
    void frozenAccountCannotMoveMoneyUntilUnfrozen() throws Exception {
        Customer c = newCustomer();
        AccountResponse account = openSavings(c);
        deposit(c, account, "5000");
        Customer other = newCustomer();
        AccountResponse otherAccount = openSavings(other);
        deposit(other, otherAccount, "5000");

        asAdminWithRemarks(post("/api/v1/admin/accounts/{id}/freeze", account.id()), "")
                .andExpect(status().isBadRequest()); // a reason is mandatory
        asAdminWithRemarks(post("/api/v1/admin/accounts/{id}/freeze", account.id()), "Suspected fraud")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("FROZEN"));
        asAdminWithRemarks(post("/api/v1/admin/accounts/{id}/freeze", account.id()), "again")
                .andExpect(status().isUnprocessableContent());

        depositHttp(c, account.id(), "100").andExpect(status().isUnprocessableContent());
        transfer(c, account.id(), otherAccount.accountNumber(), "100").andExpect(status().isUnprocessableContent());
        transfer(other, otherAccount.id(), account.accountNumber(), "100").andExpect(status().isUnprocessableContent());

        asAdminWithRemarks(post("/api/v1/admin/accounts/{id}/unfreeze", account.id()), "Cleared after KYC call")
                .andExpect(jsonPath("$.status").value("ACTIVE"));
        depositHttp(c, account.id(), "100").andExpect(status().isCreated());
        assertThat(balanceOf(account.id())).isEqualByComparingTo("5100.00");

        Long cashId = jdbc.queryForObject("SELECT id FROM accounts WHERE account_number = 'INT-CASH'", Long.class);
        asAdminWithRemarks(post("/api/v1/admin/accounts/{id}/freeze", cashId), "no")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.message").value(containsString("Internal bank accounts")));
    }

    // ---------- held transfers ----------

    @Test
    void heldTransfersAreApprovedOrRejectedByAnAdmin() throws Exception {
        Customer receiver = newCustomer();
        AccountResponse receiverAccount = openSavings(receiver);

        Customer sender1 = newCustomer();
        AccountResponse from1 = openSavings(sender1);
        deposit(sender1, from1, "200000");
        String ref1 = JsonPath.read(transfer(sender1, from1.id(), receiverAccount.accountNumber(), "150000")
                .andExpect(jsonPath("$.status").value("PENDING_REVIEW"))
                .andReturn().getResponse().getContentAsString(), "$.reference");

        Customer sender2 = newCustomer();
        AccountResponse from2 = openSavings(sender2);
        deposit(sender2, from2, "200000");
        String ref2 = JsonPath.read(transfer(sender2, from2.id(), receiverAccount.accountNumber(), "120000")
                .andReturn().getResponse().getContentAsString(), "$.reference");

        asAdmin(get("/api/v1/admin/transfers/pending").param("size", "100"))
                .andExpect(jsonPath("$.content[*].reference").value(hasItem(ref1)))
                .andExpect(jsonPath("$.content[*].reference").value(hasItem(ref2)));

        asAdminWithRemarks(post("/api/v1/admin/transfers/{ref}/approve", ref1), "Customer confirmed by phone")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));
        asAdminWithRemarks(post("/api/v1/admin/transfers/{ref}/reject", ref2), "Beneficiary flagged")
                .andExpect(jsonPath("$.status").value("REJECTED"));
        asAdminWithRemarks(post("/api/v1/admin/transfers/{ref}/approve", ref2), "too late")
                .andExpect(status().isUnprocessableContent());

        assertThat(balanceOf(receiverAccount.id())).isEqualByComparingTo("150000.00");
        assertThat(balanceOf(from2.id())).isEqualByComparingTo("200000.00"); // refunded
        assertThat(balanceOf(from1.id())).isEqualByComparingTo("50000.00");
    }

    // ---------- rate tables ----------

    @Test
    void rateEditsApplyToNewQuotesAndAreValidated() throws Exception {
        Customer c = newCustomer();
        List<Number> slabIds = JsonPath.read(mvc.perform(get("/api/v1/fds/rates").header(HttpHeaders.AUTHORIZATION, c.bearer()))
                .andReturn().getResponse().getContentAsString(), "$[?(@.minTenureMonths == 12)].id");
        Number slabId = slabIds.getFirst();
        try {
            asAdmin(put("/api/v1/admin/fds/rates/{id}", slabId).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"annualRate\":7.10}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.annualRate").value(7.10));
            mvc.perform(get("/api/v1/fds/quote?amount=10000&tenureMonths=12").header(HttpHeaders.AUTHORIZATION, c.bearer()))
                    .andExpect(jsonPath("$.annualRate").value(7.10));
            asAdmin(put("/api/v1/admin/fds/rates/{id}", slabId).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"annualRate\":25}"))
                    .andExpect(status().isBadRequest());
            mvc.perform(put("/api/v1/admin/fds/rates/{id}", slabId).header(HttpHeaders.AUTHORIZATION, c.bearer())
                            .contentType(MediaType.APPLICATION_JSON).content("{\"annualRate\":9.99}"))
                    .andExpect(status().isForbidden());
        } finally {
            jdbc.update("UPDATE fd_rate_slabs SET annual_rate = 7.00 WHERE id = ?", slabId.longValue());
        }

        try {
            asAdmin(put("/api/v1/admin/loans/products/PERSONAL").contentType(MediaType.APPLICATION_JSON)
                    .content("{\"baseRate\":10.75}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.baseRate").value(10.75));
            mvc.perform(get("/api/v1/loans/products").header(HttpHeaders.AUTHORIZATION, c.bearer()))
                    .andExpect(jsonPath("$[?(@.loanType == 'PERSONAL')].baseRate").value(hasItem(10.75)));
        } finally {
            jdbc.update("UPDATE loan_products SET base_rate = 11.00 WHERE loan_type = 'PERSONAL'");
        }
        List<String> actions = jdbc.queryForList(
                "SELECT action FROM audit_logs WHERE actor_id = ? AND action LIKE '%RATE_CHANGED' ORDER BY id DESC LIMIT 2",
                String.class, adminId());
        assertThat(actions).containsExactlyInAnyOrder("FD_RATE_CHANGED", "LOAN_RATE_CHANGED");
    }

    // ---------- user disable ----------

    @Test
    void disabledUserCannotLogInOrRefreshUntilReEnabled() throws Exception {
        RegisterRequest reg = TestData.randomRegistration();
        Customer c = newCustomer(reg);
        String loginBody = "{\"email\":\"%s\",\"password\":\"%s\"}".formatted(reg.email(), TestData.PASSWORD);
        String refreshToken = JsonPath.read(mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON).content(loginBody))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.refreshToken");

        asAdminWithRemarks(post("/api/v1/admin/users/{id}/disable", c.id()), "Account takeover suspected")
                .andExpect(jsonPath("$.enabled").value(false));

        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content(loginBody))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/auth/refresh").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + refreshToken + "\"}"))
                .andExpect(status().isUnauthorized());
        asAdminWithRemarks(post("/api/v1/admin/users/{id}/disable", adminId()), "lock myself out")
                .andExpect(status().isUnprocessableContent());

        asAdminWithRemarks(post("/api/v1/admin/users/{id}/enable", c.id()), "Verified identity")
                .andExpect(jsonPath("$.enabled").value(true));
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content(loginBody))
                .andExpect(status().isOk());
    }

    // ---------- stats ----------

    @Test
    void statsReflectNewActivity() throws Exception {
        String before = asAdmin(get("/api/v1/admin/stats")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        Customer c = newCustomer();
        depositHttp(c, openSavings(c).id(), "1234.50").andExpect(status().isCreated());
        String after = asAdmin(get("/api/v1/admin/stats")).andReturn().getResponse().getContentAsString();

        assertThat(number(after, "$.customers.total") - number(before, "$.customers.total")).isEqualTo(1);
        assertThat(number(after, "$.customers.registeredToday") - number(before, "$.customers.registeredToday"))
                .isEqualTo(1);
        assertThat(decimal(after, "$.today.deposits").subtract(decimal(before, "$.today.deposits")))
                .isEqualByComparingTo("1234.50");
        assertThat(decimal(after, "$.accounts.totalCustomerBalance")
                .subtract(decimal(before, "$.accounts.totalCustomerBalance"))).isEqualByComparingTo("1234.50");
        assertThat(JsonPath.<String>read(after, "$.businessDate")).isNotBlank();
    }

    private static long number(String json, String path) {
        return ((Number) JsonPath.read(json, path)).longValue();
    }

    private static BigDecimal decimal(String json, String path) {
        return new BigDecimal(JsonPath.read(json, path).toString());
    }
}
