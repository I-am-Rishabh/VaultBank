package com.vaultbank.loan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.vaultbank.AbstractIntegrationTest;
import com.vaultbank.TestData;
import com.vaultbank.account.dto.AccountResponse;
import com.vaultbank.transaction.dto.WithdrawRequest;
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

/**
 * The loan lifecycle over HTTP against PostgreSQL. Customers use sandbox PANs, so the mock
 * bureau gives each test exactly the credit score it needs.
 * <p>
 * EMI collection is driven through LoanRepaymentService for ONE loan at a time, so tests never
 * touch each other's loans in the shared database; the job itself is covered via its admin endpoint.
 */
class LoanFlowIT extends AbstractIntegrationTest {

    private static final String INCOME = "100000.00";

    @Autowired
    private LoanRepaymentService repaymentService;

    @Autowired
    private Clock clock;

    @AfterEach
    void ledgerReconciles() {
        assertLedgerIsConsistent(); // includes: INT-LOAN mirrors outstanding principal
    }

    // ---------- helpers ----------

    private record Borrower(Customer customer, AccountResponse account) {
    }

    private Borrower borrower(int creditScore) {
        Customer c = newCustomer(TestData.registrationWithScore(creditScore, INCOME));
        return new Borrower(c, openSavings(c));
    }

    private ResultActions apply(Borrower b, String type, String amount, int months, String key) throws Exception {
        return mvc.perform(post("/api/v1/loans")
                .header(HttpHeaders.AUTHORIZATION, b.customer().bearer())
                .header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"loanType":"%s","amount":%s,"tenureMonths":%d,"disbursementAccountId":%d}
                        """.formatted(type, amount, months, b.account().id())));
    }

    /** Applies and returns the loan id, asserting the immediate decision. */
    private long applyOk(Borrower b, String amount, int months, String expectedStatus) throws Exception {
        String body = apply(b, "PERSONAL", amount, months, UUID.randomUUID().toString())
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value(expectedStatus))
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.id")).longValue();
    }

    private ResultActions accept(Borrower b, long loanId, String key) throws Exception {
        return mvc.perform(post("/api/v1/loans/{id}/accept", loanId)
                .header(HttpHeaders.AUTHORIZATION, b.customer().bearer())
                .header("Idempotency-Key", key));
    }

    private long disbursedLoan(Borrower b, String amount, int months) throws Exception {
        long id = applyOk(b, amount, months, "APPROVED");
        accept(b, id, UUID.randomUUID().toString()).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DISBURSED"));
        return id;
    }

    private ResultActions getAs(Customer c, String url, Object... vars) throws Exception {
        return mvc.perform(get(url, vars).header(HttpHeaders.AUTHORIZATION, c.bearer()));
    }

    private LocalDate dueDate(long loanId, int number) {
        return jdbc.queryForObject("SELECT due_date FROM loan_installments WHERE loan_id = ? AND installment_number = ?",
                LocalDate.class, loanId, number);
    }

    private String loanStatus(long loanId) {
        return jdbc.queryForObject("SELECT status FROM loans WHERE id = ?", String.class, loanId);
    }

    private String installmentStatus(long loanId, int number) {
        return jdbc.queryForObject("SELECT status FROM loan_installments WHERE loan_id = ? AND installment_number = ?",
                String.class, loanId, number);
    }

    private int scoreOf(Customer c) {
        return jdbc.queryForObject("""
                SELECT r.score FROM credit_reports r JOIN users u ON u.pan = r.pan WHERE u.id = ?""", Integer.class, c.id());
    }

    private void withdrawAll(Borrower b) {
        transactionService.withdraw(b.customer().id(),
                new WithdrawRequest(b.account().id(), balanceOf(b.account().id()), "empty the account"),
                UUID.randomUUID().toString());
    }

    // ---------- products, score, preview ----------

    @Test
    void productsAndCreditScore() throws Exception {
        Borrower b = borrower(780);
        getAs(b.customer(), "/api/v1/loans/products")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].loanType").value("PERSONAL"))
                .andExpect(jsonPath("$[0].baseRate").value(11.00));
        getAs(b.customer(), "/api/v1/credit/score")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.score").value(780))
                .andExpect(jsonPath("$.band").value("EXCELLENT"))
                .andExpect(jsonPath("$.bureau").value("MOCK_BUREAU"));
    }

    @Test
    void previewShowsOfferAndFullScheduleWithoutBookingAnything() throws Exception {
        Borrower b = borrower(800);
        getAs(b.customer(), "/api/v1/loans/preview?loanType=PERSONAL&amount=300000&tenureMonths=12")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.creditScore").value(800))
                .andExpect(jsonPath("$.expectedOutcome").value("AUTO_APPROVE"))
                .andExpect(jsonPath("$.annualRate").value(11.00))
                .andExpect(jsonPath("$.emi").value(26514.50))
                .andExpect(jsonPath("$.foir").value(0.2651))
                .andExpect(jsonPath("$.schedule.length()").value(12))
                .andExpect(jsonPath("$.schedule[11].closingBalance").value(0.00));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM loans WHERE user_id = ?", Integer.class, b.customer().id()))
                .isZero();
    }

    @Test
    void productLimitsAndOwnershipAreEnforced() throws Exception {
        Borrower b = borrower(800);
        apply(b, "PERSONAL", "5000", 12, "k1").andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.message").value(containsString("between INR 10000.00")));
        apply(b, "HOME", "1000000", 12, "k2").andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.message").value(containsString("between 60 and 360 months")));
        apply(b, "PERSONAL", "100000", 400, "k3").andExpect(status().isBadRequest());

        Borrower other = borrower(800);
        mvc.perform(post("/api/v1/loans")
                        .header(HttpHeaders.AUTHORIZATION, b.customer().bearer())
                        .header("Idempotency-Key", "k4")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"loanType":"PERSONAL","amount":100000,"tenureMonths":12,"disbursementAccountId":%d}
                                """.formatted(other.account().id())))
                .andExpect(status().isNotFound());
    }

    // ---------- decisions ----------

    @Test
    void excellentScoreIsAutoApprovedAndAcceptanceDisbursesThroughTheLedger() throws Exception {
        Borrower b = borrower(780);
        long loanId = applyOk(b, "300000", 12, "APPROVED");

        getAs(b.customer(), "/api/v1/loans/{id}/schedule", loanId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.projected").value(true))
                .andExpect(jsonPath("$.installments.length()").value(12));

        String key = UUID.randomUUID().toString();
        accept(b, loanId, key)
                .andExpect(status().isOk())
                .andExpect(header().string("Idempotent-Replayed", "false"))
                .andExpect(jsonPath("$.status").value("DISBURSED"))
                .andExpect(jsonPath("$.outstandingPrincipal").value(300000.00));
        assertThat(balanceOf(b.account().id())).isEqualByComparingTo("300000.00");

        // retry with the same key: replayed, no second disbursal
        accept(b, loanId, key).andExpect(status().isOk()).andExpect(header().string("Idempotent-Replayed", "true"));
        assertThat(balanceOf(b.account().id())).isEqualByComparingTo("300000.00");
        // a new key cannot disburse twice either
        accept(b, loanId, UUID.randomUUID().toString()).andExpect(status().isUnprocessableContent());

        getAs(b.customer(), "/api/v1/loans/{id}/schedule", loanId)
                .andExpect(jsonPath("$.projected").value(false))
                .andExpect(jsonPath("$.installments[0].status").value("PENDING"))
                .andExpect(jsonPath("$.installments[0].dueDate").value(
                        LoanCalculator.dueDate(LocalDate.now(clock), 1, 5).toString()));
    }

    @Test
    void reviewBandNeedsAnOfficerAndOnlyAdminsCanDecide() throws Exception {
        Borrower b = borrower(720);
        String body = apply(b, "PERSONAL", "200000", 24, UUID.randomUUID().toString())
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("UNDER_REVIEW"))
                .andExpect(jsonPath("$.riskBand").value("GOOD"))
                .andExpect(jsonPath("$.annualRate").value(12.00))  // base 11 + 1
                .andReturn().getResponse().getContentAsString();
        long loanId = ((Number) JsonPath.read(body, "$.id")).longValue();

        accept(b, loanId, UUID.randomUUID().toString()).andExpect(status().isUnprocessableContent());
        mvc.perform(post("/api/v1/admin/loans/{id}/approve", loanId)
                        .header(HttpHeaders.AUTHORIZATION, b.customer().bearer())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"remarks\":\"self-approve\"}"))
                .andExpect(status().isForbidden());

        String admin = adminBearer();
        mvc.perform(get("/api/v1/admin/loans?size=100&sort=createdAt,desc").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].id").value(hasItem((int) loanId)));
        mvc.perform(post("/api/v1/admin/loans/{id}/approve", loanId)
                        .header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"remarks\":\"salary slips verified\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.reviewRemarks").value("salary slips verified"));
        // a second decision on the same loan is refused by the state machine
        mvc.perform(post("/api/v1/admin/loans/{id}/reject", loanId)
                        .header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"remarks\":\"too late\"}"))
                .andExpect(status().isUnprocessableContent());

        accept(b, loanId, UUID.randomUUID().toString()).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DISBURSED"));
        assertThat(balanceOf(b.account().id())).isEqualByComparingTo("200000.00");
    }

    @Test
    void officerCanRejectAndRemarksAreRequired() throws Exception {
        Borrower b = borrower(660);
        long loanId = applyOk(b, "100000", 24, "UNDER_REVIEW");
        String admin = adminBearer();
        mvc.perform(post("/api/v1/admin/loans/{id}/reject", loanId)
                        .header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"remarks\":\"\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/admin/loans/{id}/reject", loanId)
                        .header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"remarks\":\"unstable income\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"));
    }

    @Test
    void scoreBelowSixFiftyIsRejectedWithAReason() throws Exception {
        Borrower b = borrower(640);
        String body = apply(b, "PERSONAL", "100000", 12, UUID.randomUUID().toString())
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.riskBand").value("POOR"))
                .andExpect(jsonPath("$.decisionReason").value(containsString("below the minimum of 650")))
                .andReturn().getResponse().getContentAsString();
        long loanId = ((Number) JsonPath.read(body, "$.id")).longValue();
        getAs(b.customer(), "/api/v1/loans/{id}/schedule", loanId).andExpect(status().isUnprocessableContent());
    }

    @Test
    void foirCountsLoansAlreadyApprovedButNotYetDisbursed() throws Exception {
        Borrower b = borrower(800);
        applyOk(b, "300000", 12, "APPROVED"); // EMI 26,514.50 = 26.5% of income
        // the same again would make 53%: over the 50% cap
        apply(b, "PERSONAL", "300000", 12, UUID.randomUUID().toString())
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.decisionReason").value(containsString("53.0% of monthly income")));
    }

    // ---------- EMI collection ----------

    @Test
    void dueEmiIsDebitedAndSplitIntoPrincipalAndInterest() throws Exception {
        Borrower b = borrower(800);
        long loanId = disbursedLoan(b, "100000", 12); // EMI 8,838.17 at 11%
        BigDecimal interestBefore = balanceOfSystem("INT-LOAN-INTEREST");

        // the day before it is due, nothing happens
        assertThat(repaymentService.collectDue(loanId, dueDate(loanId, 1).minusDays(1)).skipped()).isTrue();

        LoanRepaymentService.CollectionResult r = repaymentService.collectDue(loanId, dueDate(loanId, 1));
        assertThat(r.installmentsPaid()).isEqualTo(1);
        assertThat(balanceOf(b.account().id())).isEqualByComparingTo("91161.83");
        assertThat(installmentStatus(loanId, 1)).isEqualTo("PAID");
        assertThat(installmentStatus(loanId, 2)).isEqualTo("PENDING");
        BigDecimal interest = jdbc.queryForObject(
                "SELECT interest_component FROM loan_installments WHERE loan_id = ? AND installment_number = 1",
                BigDecimal.class, loanId);
        assertThat(balanceOfSystem("INT-LOAN-INTEREST").subtract(interestBefore)).isEqualByComparingTo(interest);

        // running it again for the same date is a no-op
        assertThat(repaymentService.collectDue(loanId, dueDate(loanId, 1)).skipped()).isTrue();
        assertThat(balanceOf(b.account().id())).isEqualByComparingTo("91161.83");
    }

    @Test
    void missedEmiChargesOneLateFeeLowersTheScoreAndIsCaughtUpLater() throws Exception {
        Borrower b = borrower(800);
        long loanId = disbursedLoan(b, "100000", 12);
        withdrawAll(b);
        LocalDate due1 = dueDate(loanId, 1);

        LoanRepaymentService.CollectionResult miss = repaymentService.collectDue(loanId, due1);
        assertThat(miss.installmentsMissed()).isEqualTo(1);
        assertThat(loanStatus(loanId)).isEqualTo("OVERDUE");
        assertThat(installmentStatus(loanId, 1)).isEqualTo("OVERDUE");
        assertThat(scoreOf(b.customer())).isEqualTo(770);

        // the next day's run retries, but never fines or reports the same EMI twice
        assertThat(repaymentService.collectDue(loanId, due1.plusDays(1)).installmentsMissed()).isZero();
        assertThat(scoreOf(b.customer())).isEqualTo(770);
        assertThat(jdbc.queryForObject("SELECT late_fee FROM loan_installments WHERE loan_id = ? AND installment_number = 1",
                BigDecimal.class, loanId)).isEqualByComparingTo("500.00");

        // customer tops up; at the second due date both EMIs (and the fee) are collected, oldest first
        BigDecimal feesBefore = balanceOfSystem("INT-LOAN-FEES");
        deposit(b.customer(), b.account(), "20000");
        LoanRepaymentService.CollectionResult catchUp = repaymentService.collectDue(loanId, dueDate(loanId, 2));
        assertThat(catchUp.installmentsPaid()).isEqualTo(2);
        assertThat(balanceOf(b.account().id())).isEqualByComparingTo("1823.66"); // 20000 - (8838.17 + 500) - 8838.17
        assertThat(balanceOfSystem("INT-LOAN-FEES").subtract(feesBefore)).isEqualByComparingTo("500.00");
        assertThat(loanStatus(loanId)).isEqualTo("DISBURSED");
        getAs(b.customer(), "/api/v1/credit/score").andExpect(jsonPath("$.missedPayments").value(1));
    }

    @Test
    void finalEmiClosesTheLoan() throws Exception {
        Borrower b = borrower(800);
        long loanId = disbursedLoan(b, "100000", 6); // 6 x 17,205.45 > 1,00,000: needs a top-up
        deposit(b.customer(), b.account(), "5000");

        LoanRepaymentService.CollectionResult r = repaymentService.collectDue(loanId, dueDate(loanId, 6));
        assertThat(r.installmentsPaid()).isEqualTo(6);
        assertThat(r.closed()).isTrue();
        assertThat(loanStatus(loanId)).isEqualTo("CLOSED");
        BigDecimal totalPaid = jdbc.queryForObject(
                "SELECT SUM(emi_amount) FROM loan_installments WHERE loan_id = ?", BigDecimal.class, loanId);
        assertThat(balanceOf(b.account().id())).isEqualByComparingTo(new BigDecimal("105000.00").subtract(totalPaid));
        getAs(b.customer(), "/api/v1/loans/{id}", loanId)
                .andExpect(jsonPath("$.status").value("CLOSED"))
                .andExpect(jsonPath("$.outstandingPrincipal").value(0.00));
        // a closed loan's EMI capacity is free again
        assertThat(repaymentService.collectDue(loanId, dueDate(loanId, 6).plusMonths(1)).skipped()).isTrue();
    }

    @Test
    void emiRunIsAdminOnlyAndFutureDatesNeedDemoMode() throws Exception {
        Customer c = newCustomer();
        mvc.perform(post("/api/v1/admin/loans/emi-run").header(HttpHeaders.AUTHORIZATION, c.bearer()))
                .andExpect(status().isForbidden());
        String admin = adminBearer();
        mvc.perform(post("/api/v1/admin/loans/emi-run").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.businessDate").value(LocalDate.now(clock).toString()))
                .andExpect(jsonPath("$.failed").value(0));
        mvc.perform(post("/api/v1/admin/loans/emi-run?asOf=" + LocalDate.now(clock).plusMonths(2))
                        .header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isBadRequest());
    }

    private BigDecimal balanceOfSystem(String accountNumber) {
        return jdbc.queryForObject("SELECT balance FROM accounts WHERE account_number = ?", BigDecimal.class, accountNumber);
    }
}
