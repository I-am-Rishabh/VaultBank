package com.vaultbank.transaction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.vaultbank.AbstractIntegrationTest;
import com.vaultbank.account.AccountNumbers;
import com.vaultbank.account.dto.AccountResponse;
import com.vaultbank.ledger.TransactionStatus;
import com.vaultbank.transaction.dto.TransactionResponse;
import com.vaultbank.transaction.dto.TransferRequest;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/** Accounts and money movements over HTTP against real PostgreSQL. After each test the ledger must reconcile. */
class TransactionFlowIT extends AbstractIntegrationTest {

    @Autowired
    private TransferReviewService reviewService;

    @AfterEach
    void ledgerReconciles() {
        assertLedgerIsConsistent();
    }

    // ---------- helpers ----------

    private ResultActions postMoney(String path, Customer c, String key, String json) throws Exception {
        var request = post("/api/v1/transactions/" + path)
                .header(HttpHeaders.AUTHORIZATION, c.bearer())
                .contentType(MediaType.APPLICATION_JSON).content(json);
        if (key != null) {
            request.header("Idempotency-Key", key);
        }
        return mvc.perform(request);
    }

    private ResultActions deposit(Customer c, Long accountId, String amount, String key) throws Exception {
        return postMoney("deposit", c, key, "{\"accountId\":%d,\"amount\":%s}".formatted(accountId, amount));
    }

    private ResultActions transfer(Customer c, Long fromId, String toNumber, String amount) throws Exception {
        return postMoney("transfer", c, UUID.randomUUID().toString(),
                "{\"fromAccountId\":%d,\"toAccountNumber\":\"%s\",\"amount\":%s}".formatted(fromId, toNumber, amount));
    }

    private ResultActions history(Customer c, String query) throws Exception {
        return mvc.perform(get("/api/v1/transactions" + query).header(HttpHeaders.AUTHORIZATION, c.bearer()));
    }

    private static String body(ResultActions result) throws Exception {
        return result.andReturn().getResponse().getContentAsString();
    }

    // ---------- accounts ----------

    @Test
    void openAccountGeneratesValidNumberAndOnlyOwnerCanSeeIt() throws Exception {
        Customer owner = newCustomer();
        String json = body(mvc.perform(post("/api/v1/accounts").header(HttpHeaders.AUTHORIZATION, owner.bearer())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"type\":\"SAVINGS\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.balance").value(0.0)));
        String number = JsonPath.read(json, "$.accountNumber");
        Integer id = JsonPath.read(json, "$.id");
        assertThat(AccountNumbers.isValid(number)).isTrue();

        mvc.perform(get("/api/v1/accounts").header(HttpHeaders.AUTHORIZATION, owner.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].accountNumber").value(number));

        Customer stranger = newCustomer();
        mvc.perform(get("/api/v1/accounts/" + id).header(HttpHeaders.AUTHORIZATION, stranger.bearer()))
                .andExpect(status().isNotFound());
    }

    @Test
    void customersCannotOpenInternalAccounts() throws Exception {
        Customer c = newCustomer();
        mvc.perform(post("/api/v1/accounts").header(HttpHeaders.AUTHORIZATION, c.bearer())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"type\":\"INTERNAL\"}"))
                .andExpect(status().isBadRequest());
    }

    // ---------- idempotency ----------

    @Test
    void depositWithSameKeyIsAppliedOnceAndReplayed() throws Exception {
        Customer c = newCustomer();
        AccountResponse account = openSavings(c);
        String key = UUID.randomUUID().toString();

        String first = body(deposit(c, account.id(), "1000.00", key)
                .andExpect(status().isCreated())
                .andExpect(header().string("Idempotent-Replayed", "false"))
                .andExpect(jsonPath("$.accountBalanceAfter").value(1000.0)));
        String second = body(deposit(c, account.id(), "1000.00", key)
                .andExpect(status().isCreated())
                .andExpect(header().string("Idempotent-Replayed", "true")));

        assertThat((String) JsonPath.read(second, "$.reference")).isEqualTo(JsonPath.read(first, "$.reference"));
        assertThat(balanceOf(account.id())).isEqualByComparingTo("1000.00");
    }

    @Test
    void reusingKeyForDifferentRequestIs409() throws Exception {
        Customer c = newCustomer();
        AccountResponse account = openSavings(c);
        String key = UUID.randomUUID().toString();
        deposit(c, account.id(), "100.00", key).andExpect(status().isCreated());

        deposit(c, account.id(), "999.00", key)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("This Idempotency-Key was already used for a different request"));
        assertThat(balanceOf(account.id())).isEqualByComparingTo("100.00");
    }

    @Test
    void idempotencyKeyIsRequiredAndValidated() throws Exception {
        Customer c = newCustomer();
        AccountResponse account = openSavings(c);

        deposit(c, account.id(), "10.00", null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Required header 'Idempotency-Key' is missing"));
        deposit(c, account.id(), "10.00", "has spaces!")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("Idempotency-Key"));
    }

    @Test
    void amountsWithMoreThanTwoDecimalsAreRejectedNotRounded() throws Exception {
        Customer c = newCustomer();
        AccountResponse account = openSavings(c);
        deposit(c, account.id(), "10.005", UUID.randomUUID().toString())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("amount"));
    }

    // ---------- withdraw ----------

    @Test
    void overdraftIsRejectedAndNothingChanges() throws Exception {
        Customer c = newCustomer();
        AccountResponse account = openSavings(c);
        deposit(c, account, "500.00");

        postMoney("withdraw", c, UUID.randomUUID().toString(),
                "{\"accountId\":%d,\"amount\":500.01}".formatted(account.id()))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.message").value("Insufficient balance: available INR 500.00, requested INR 500.01"));
        postMoney("withdraw", c, UUID.randomUUID().toString(),
                "{\"accountId\":%d,\"amount\":500.00}".formatted(account.id()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.accountBalanceAfter").value(0.0));
    }

    // ---------- transfers ----------

    @Test
    void transferToAnotherCustomerUpdatesBothSidesAndStatements() throws Exception {
        Customer alice = newCustomer();
        Customer bob = newCustomer();
        AccountResponse aliceAcc = openSavings(alice);
        AccountResponse bobAcc = openSavings(bob);
        deposit(alice, aliceAcc, "5000.00");

        transfer(alice, aliceAcc.id(), bobAcc.accountNumber(), "1200.00")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.accountBalanceAfter").value(3800.0));

        assertThat(balanceOf(bobAcc.id())).isEqualByComparingTo("1200.00");
        history(bob, "?type=TRANSFER")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].direction").value("CREDIT"))
                .andExpect(jsonPath("$.content[0].counterpartyAccountNumber").value(aliceAcc.accountNumber()))
                .andExpect(jsonPath("$.content[0].balanceAfter").value(1200.0));
        history(alice, "?accountId=" + aliceAcc.id())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].direction").value("DEBIT")); // newest first
    }

    @Test
    void mistypedAccountNumberIsCaughtByChecksum() throws Exception {
        Customer alice = newCustomer();
        AccountResponse aliceAcc = openSavings(alice);
        AccountResponse bobAcc = openSavings(newCustomer());
        String number = bobAcc.accountNumber();
        String typo = number.substring(0, 10) + (char) ('0' + (number.charAt(10) - '0' + 1) % 10);

        transfer(alice, aliceAcc.id(), typo, "1.00")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("toAccountNumber"));
    }

    @Test
    void cannotTransferFromAnotherCustomersAccount() throws Exception {
        Customer victim = newCustomer();
        AccountResponse victimAcc = openSavings(victim);
        deposit(victim, victimAcc, "1000.00");
        Customer thief = newCustomer();
        AccountResponse thiefAcc = openSavings(thief);

        transfer(thief, victimAcc.id(), thiefAcc.accountNumber(), "1000.00").andExpect(status().isNotFound());
        assertThat(balanceOf(victimAcc.id())).isEqualByComparingTo("1000.00");
    }

    @Test
    void highValueTransferIsHeldThenApprovedByAdmin() throws Exception {
        Customer alice = newCustomer();
        Customer bob = newCustomer();
        AccountResponse aliceAcc = openSavings(alice);
        AccountResponse bobAcc = openSavings(bob);
        deposit(alice, aliceAcc, "300000.00");

        String json = body(transfer(alice, aliceAcc.id(), bobAcc.accountNumber(), "150000.00")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING_REVIEW"))
                .andExpect(jsonPath("$.flaggedForReview").value(true)));
        UUID reference = UUID.fromString(JsonPath.read(json, "$.reference"));

        // Money has left Alice but not yet reached Bob: it sits in the suspense account
        assertThat(balanceOf(aliceAcc.id())).isEqualByComparingTo("150000.00");
        assertThat(balanceOf(bobAcc.id())).isEqualByComparingTo("0.00");
        assertLedgerIsConsistent();

        TransactionResponse approved = reviewService.approve(reference, adminId(), "KYC verified");
        assertThat(approved.status()).isEqualTo(TransactionStatus.COMPLETED);
        assertThat(balanceOf(bobAcc.id())).isEqualByComparingTo("150000.00");

        mvc.perform(get("/api/v1/transactions/" + reference).header(HttpHeaders.AUTHORIZATION, bob.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));
    }

    @Test
    void rejectedHeldTransferRefundsSender() throws Exception {
        Customer alice = newCustomer();
        AccountResponse aliceAcc = openSavings(alice);
        AccountResponse bobAcc = openSavings(newCustomer());
        deposit(alice, aliceAcc, "200000.00");

        TransactionResponse held = transactionService.transfer(alice.id(),
                new TransferRequest(aliceAcc.id(), bobAcc.accountNumber(), new BigDecimal("120000.00"), null),
                UUID.randomUUID().toString()).value();
        reviewService.reject(held.reference(), adminId(), "Suspicious beneficiary");

        assertThat(balanceOf(aliceAcc.id())).isEqualByComparingTo("200000.00");
        assertThat(balanceOf(bobAcc.id())).isEqualByComparingTo("0.00");
        assertThat(jdbc.queryForObject("SELECT status FROM transactions WHERE reference = ?", String.class, held.reference()))
                .isEqualTo("REJECTED");
    }

    @Test
    void dailyLimitAppliesToOtherCustomersButNotOwnAccounts() throws Exception {
        Customer alice = newCustomer();
        AccountResponse main = openSavings(alice);
        AccountResponse second = openSavings(alice);
        AccountResponse bobAcc = openSavings(newCustomer());
        deposit(alice, main, "500000.00");

        transfer(alice, main.id(), bobAcc.accountNumber(), "100000.00").andExpect(status().isCreated());
        transfer(alice, main.id(), bobAcc.accountNumber(), "100000.00").andExpect(status().isCreated());
        transfer(alice, main.id(), bobAcc.accountNumber(), "0.01")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.message").value(
                        "Daily transfer limit of INR 200000.00 exceeded; remaining today: INR 0.00"));

        transfer(alice, main.id(), second.accountNumber(), "50000.00").andExpect(status().isCreated());
    }

    // ---------- history ----------

    @Test
    void historySupportsFiltersPaginationAndRejectsBadInput() throws Exception {
        Customer c = newCustomer();
        AccountResponse account = openSavings(c);
        deposit(c, account, "100.00");
        deposit(c, account, "200.00");
        deposit(c, account, "300.00");
        postMoney("withdraw", c, UUID.randomUUID().toString(),
                "{\"accountId\":%d,\"amount\":50.00}".formatted(account.id())).andExpect(status().isCreated());

        history(c, "?type=DEPOSIT").andExpect(jsonPath("$.totalElements").value(3));
        history(c, "?size=3&page=1")
                .andExpect(jsonPath("$.totalElements").value(4))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.content.length()").value(1));
        history(c, "?sort=amount,desc").andExpect(jsonPath("$.content[0].amount").value(300.0));
        history(c, "?from=" + LocalDate.now().plusDays(2)).andExpect(jsonPath("$.totalElements").value(0));

        history(c, "?sort=balanceAfter").andExpect(status().isBadRequest());
        history(c, "?from=2026-02-01&to=2026-01-01").andExpect(status().isBadRequest());
        history(c, "?type=NOPE").andExpect(status().isBadRequest());
    }

    @Test
    void transactionDetailIsHiddenFromUninvolvedCustomers() throws Exception {
        Customer c = newCustomer();
        AccountResponse account = openSavings(c);
        String json = body(deposit(c, account.id(), "10.00", UUID.randomUUID().toString()));
        String reference = JsonPath.read(json, "$.reference");

        mvc.perform(get("/api/v1/transactions/" + reference).header(HttpHeaders.AUTHORIZATION, newCustomer().bearer()))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/transactions/" + reference).header(HttpHeaders.AUTHORIZATION, c.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("DEPOSIT"));
    }

    @Test
    void moneyEndpointsRequireAuthentication() throws Exception {
        mvc.perform(post("/api/v1/transactions/deposit").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/accounts"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Authentication")));
        history(newCustomer(), "").andExpect(jsonPath("$.content[*].type", org.hamcrest.Matchers.not(hasItem("X"))));
    }
}
