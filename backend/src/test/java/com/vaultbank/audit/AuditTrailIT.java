package com.vaultbank.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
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
import com.vaultbank.auth.dto.RegisterRequest;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/** The audit trail: what is recorded, with which context, how it is searched, and that it cannot be edited. */
class AuditTrailIT extends AbstractIntegrationTest {

    @Autowired
    private Clock clock;

    @AfterEach
    void ledgerReconciles() {
        assertLedgerIsConsistent();
    }

    private ResultActions deposit(Customer c, Long accountId, String amount, String key) throws Exception {
        return mvc.perform(post("/api/v1/transactions/deposit")
                .header(HttpHeaders.AUTHORIZATION, c.bearer())
                .header("Idempotency-Key", key)
                .header(HttpHeaders.USER_AGENT, "AuditTrailIT/1.0")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"accountId\":%d,\"amount\":%s}".formatted(accountId, amount)));
    }

    @Test
    void moneyMovementIsRecordedOnceWithAmountIpAndUserAgent() throws Exception {
        Customer c = newCustomer();
        AccountResponse account = openSavings(c);
        String key = UUID.randomUUID().toString();
        String reference = JsonPath.read(deposit(c, account.id(), "2500.00", key)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.reference");
        // an idempotent replay returns the stored response and must NOT be audited again
        deposit(c, account.id(), "2500.00", key).andExpect(header().string("Idempotent-Replayed", "true"));

        Map<String, Object> row = jdbc.queryForMap(
                "SELECT * FROM audit_logs WHERE action = 'DEPOSIT' AND entity_id = ?", reference); // fails if 2 rows
        assertThat(row.get("actor_id")).isEqualTo(c.id());
        assertThat(row.get("entity_type")).isEqualTo("TRANSACTION");
        assertThat(row.get("amount").toString()).isEqualTo("2500.00");
        assertThat(row.get("ip_address")).isEqualTo("127.0.0.1");
        assertThat(row.get("user_agent")).isEqualTo("AuditTrailIT/1.0");
        assertThat((String) row.get("details")).contains(account.accountNumber());

        mvc.perform(get("/api/v1/users/me/activity").header(HttpHeaders.AUTHORIZATION, c.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].action").value("DEPOSIT"))
                .andExpect(jsonPath("$.content[0].actorEmail").value(c.email()))
                .andExpect(jsonPath("$.content[*].action").value(hasItem("ACCOUNT_OPENED")))
                .andExpect(jsonPath("$.content[*].action").value(hasItem("REGISTER")));
    }

    @Test
    void failedBusinessActionsLeaveNoAuditRow() throws Exception {
        Customer c = newCustomer();
        AccountResponse account = openSavings(c);
        mvc.perform(post("/api/v1/transactions/withdraw")
                        .header(HttpHeaders.AUTHORIZATION, c.bearer())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"accountId\":%d,\"amount\":100}".formatted(account.id())))
                .andExpect(status().isUnprocessableContent()); // insufficient balance
        assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_logs WHERE actor_id = ? AND action = 'WITHDRAWAL'",
                Integer.class, c.id())).isZero();
    }

    @Test
    void loginAndFailedLoginAreRecorded() throws Exception {
        RegisterRequest reg = TestData.randomRegistration();
        Customer c = newCustomer(reg);
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\",\"password\":\"Wrong@Pass1\"}".formatted(reg.email())))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(reg.email(), TestData.PASSWORD)))
                .andExpect(status().isOk());

        mvc.perform(get("/api/v1/admin/audit-logs").header(HttpHeaders.AUTHORIZATION, adminBearer())
                        .param("action", "LOGIN_FAILED").param("size", "5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].details").value(containsString(reg.email())))
                .andExpect(jsonPath("$.content[0].actorId").doesNotExist())
                .andExpect(jsonPath("$.content[0].ipAddress").value("127.0.0.1"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_logs WHERE actor_id = ? AND action = 'LOGIN'",
                Integer.class, c.id())).isEqualTo(1);
    }

    @Test
    void adminSearchFiltersByActorEntityAndDate() throws Exception {
        Customer c = newCustomer();
        AccountResponse account = openSavings(c);
        String admin = adminBearer();
        String today = LocalDate.now(clock).toString();

        mvc.perform(get("/api/v1/admin/audit-logs").header(HttpHeaders.AUTHORIZATION, admin)
                        .param("actorId", c.id().toString()))
                .andExpect(jsonPath("$.totalElements").value(2)) // REGISTER + ACCOUNT_OPENED
                .andExpect(jsonPath("$.content[0].action").value("ACCOUNT_OPENED")); // newest first
        mvc.perform(get("/api/v1/admin/audit-logs").header(HttpHeaders.AUTHORIZATION, admin)
                        .param("entityType", "ACCOUNT").param("entityId", account.accountNumber())
                        .param("from", today).param("to", today))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].actorId").value(c.id().intValue()));
        mvc.perform(get("/api/v1/admin/audit-logs").header(HttpHeaders.AUTHORIZATION, admin)
                        .param("actorId", c.id().toString()).param("to", LocalDate.now(clock).minusDays(1).toString()))
                .andExpect(jsonPath("$.totalElements").value(0));
        mvc.perform(get("/api/v1/admin/audit-logs").header(HttpHeaders.AUTHORIZATION, admin).param("action", "NOPE"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void scheduledJobsAreRecordedWithTheTriggeringAdmin() throws Exception {
        mvc.perform(post("/api/v1/admin/loans/emi-run").header(HttpHeaders.AUTHORIZATION, adminBearer()))
                .andExpect(status().isOk());
        Map<String, Object> row = jdbc.queryForMap(
                "SELECT * FROM audit_logs WHERE action = 'JOB_RUN' AND entity_id = 'LOAN_EMI' ORDER BY id DESC LIMIT 1");
        assertThat(row.get("actor_id")).isEqualTo(adminId());
        assertThat((String) row.get("details")).contains("installmentsPaid");
    }

    @Test
    void auditLogIsAppendOnlyInTheDatabase() {
        newCustomer(); // guarantees at least one row
        assertThatThrownBy(() -> jdbc.update("UPDATE audit_logs SET details = 'tampered'"))
                .isInstanceOf(DataAccessException.class).hasMessageContaining("append-only");
        assertThatThrownBy(() -> jdbc.update("DELETE FROM audit_logs"))
                .isInstanceOf(DataAccessException.class).hasMessageContaining("append-only");
        assertThatThrownBy(() -> jdbc.execute("TRUNCATE audit_logs"))
                .isInstanceOf(DataAccessException.class).hasMessageContaining("append-only");
    }
}
