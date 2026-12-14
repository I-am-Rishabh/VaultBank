package com.vaultbank.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.vaultbank.AbstractIntegrationTest;
import java.time.LocalDate;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/** End-to-end auth over HTTP (MockMvc) against real PostgreSQL. */
class AuthFlowIT extends AbstractIntegrationTest {

    private static final String PASSWORD = "Str0ng@Pass";

    // ---------- helpers ----------

    /** Unique email/phone/PAN per call: tests never collide, so no cleanup is needed. */
    private record Applicant(String email, String phone, String pan, LocalDate dob) {
        static Applicant random(LocalDate dob) {
            ThreadLocalRandom r = ThreadLocalRandom.current();
            String letters = "ABCDEFGHIJKLMNOPQRSTUVWXYZ";
            StringBuilder pan = new StringBuilder();
            for (int i = 0; i < 5; i++) pan.append(letters.charAt(r.nextInt(26)));
            pan.append(String.format("%04d", r.nextInt(10_000))).append(letters.charAt(r.nextInt(26)));
            return new Applicant("user" + System.nanoTime() + "@example.com",
                    "9" + String.format("%09d", r.nextLong(1_000_000_000L)), pan.toString(), dob);
        }
    }

    private static String registerJson(Applicant a, String password) {
        return """
                {"fullName":"Test User","email":"%s","phone":"%s","pan":"%s",
                 "dateOfBirth":"%s","monthlyIncome":75000.00,"password":"%s"}
                """.formatted(a.email(), a.phone(), a.pan(), a.dob(), password);
    }

    private ResultActions register(Applicant a) throws Exception {
        return mvc.perform(post("/api/v1/auth/register")
                .contentType(MediaType.APPLICATION_JSON).content(registerJson(a, PASSWORD)));
    }

    private ResultActions login(String email, String password) throws Exception {
        return mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, password)));
    }

    private ResultActions refresh(String refreshToken) throws Exception {
        return mvc.perform(post("/api/v1/auth/refresh").contentType(MediaType.APPLICATION_JSON)
                .content("{\"refreshToken\":\"%s\"}".formatted(refreshToken)));
    }

    private static String field(ResultActions result, String path) throws Exception {
        return JsonPath.read(result.andReturn().getResponse().getContentAsString(), path);
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }

    // ---------- registration ----------

    @Test
    void registerSignsInAndProfileIsReadableWithAccessToken() throws Exception {
        Applicant a = Applicant.random(LocalDate.of(1992, 3, 10));
        ResultActions result = register(a)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.refreshToken").isNotEmpty())
                .andExpect(jsonPath("$.user.email").value(a.email()))
                .andExpect(jsonPath("$.user.role").value("CUSTOMER"))
                .andExpect(jsonPath("$.user.maskedPan").value("******" + a.pan().substring(6)))
                .andExpect(jsonPath("$.user.seniorCitizen").value(false))
                .andExpect(jsonPath("$.user.passwordHash").doesNotExist());

        mvc.perform(get("/api/v1/users/me").header(HttpHeaders.AUTHORIZATION, bearer(field(result, "$.accessToken"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(a.email()));
    }

    @Test
    void seniorCitizenIsDerivedFromDateOfBirth() throws Exception {
        register(Applicant.random(LocalDate.now().minusYears(65)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.user.seniorCitizen").value(true));
    }

    @Test
    void duplicateEmailIsRejectedEvenWithDifferentCase() throws Exception {
        Applicant first = Applicant.random(LocalDate.of(1990, 1, 1));
        register(first).andExpect(status().isCreated());

        Applicant sameEmailUpperCase = new Applicant(first.email().toUpperCase(),
                Applicant.random(first.dob()).phone(), Applicant.random(first.dob()).pan(), first.dob());
        register(sameEmailUpperCase)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("An account with this email already exists"));
    }

    @Test
    void invalidRegistrationReportsEveryBadField() throws Exception {
        mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON).content("""
                        {"fullName":"X","email":"not-an-email","phone":"12345","pan":"BAD",
                         "dateOfBirth":"1990-01-01","monthlyIncome":-1,"password":"weak"}
                        """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.fieldErrors[*].field").value(org.hamcrest.Matchers.hasItems(
                        "fullName", "email", "phone", "pan", "monthlyIncome", "password")));
    }

    // ---------- login ----------

    @Test
    void wrongPasswordAndUnknownEmailGiveTheSameAnswer() throws Exception {
        Applicant a = Applicant.random(LocalDate.of(1990, 1, 1));
        register(a).andExpect(status().isCreated());

        login(a.email(), "Wr0ng@Pass").andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid email or password"));
        login("nobody-" + a.email(), PASSWORD).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid email or password"));
    }

    @Test
    void loginIsCaseInsensitiveOnEmail() throws Exception {
        Applicant a = Applicant.random(LocalDate.of(1990, 1, 1));
        register(a).andExpect(status().isCreated());

        login(a.email().toUpperCase(), PASSWORD).andExpect(status().isOk())
                .andExpect(jsonPath("$.user.email").value(a.email()));
    }

    // ---------- access token ----------

    @Test
    void protectedEndpointWithoutTokenIs401WithStandardBody() throws Exception {
        mvc.perform(get("/api/v1/users/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.error").value("Unauthorized"))
                .andExpect(jsonPath("$.message").value("Authentication is required to access this resource"))
                .andExpect(jsonPath("$.path").value("/api/v1/users/me"));
    }

    @Test
    void tamperedTokenIsRejected() throws Exception {
        mvc.perform(get("/api/v1/users/me").header(HttpHeaders.AUTHORIZATION, bearer("eyJhbGciOiJIUzI1NiJ9.e30.bad")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Access token is invalid"));
    }

    // ---------- refresh rotation & logout ----------

    @Test
    void refreshRotatesTokenAndReplayRevokesTheWholeFamily() throws Exception {
        Applicant a = Applicant.random(LocalDate.of(1990, 1, 1));
        String rt1 = field(register(a), "$.refreshToken");

        // 1. Legitimate refresh: a new pair, and the refresh token changes
        String rt2 = field(refresh(rt1).andExpect(status().isOk()), "$.refreshToken");
        assertThat(rt2).isNotEqualTo(rt1);

        // 2. Attacker replays the stolen old token -> rejected, and the family is burned
        refresh(rt1).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Refresh token has been revoked; please log in again"));

        // 3. So even the legitimate newest token no longer works: the user must log in again
        refresh(rt2).andExpect(status().isUnauthorized());
        login(a.email(), PASSWORD).andExpect(status().isOk());
    }

    @Test
    void logoutRevokesRefreshTokenAndIsIdempotent() throws Exception {
        String rt = field(register(Applicant.random(LocalDate.of(1990, 1, 1))), "$.refreshToken");

        mvc.perform(post("/api/v1/auth/logout").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"%s\"}".formatted(rt)))
                .andExpect(status().isNoContent());
        refresh(rt).andExpect(status().isUnauthorized());

        mvc.perform(post("/api/v1/auth/logout").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"never-issued\"}"))
                .andExpect(status().isNoContent());
    }

    @Test
    void unknownRefreshTokenIs401() throws Exception {
        refresh("made-up-token").andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Refresh token is invalid"));
    }

    // ---------- roles ----------

    @Test
    void seededAdminCanLoginAndReachAdminOnlyEndpointsButCustomerCannot() throws Exception {
        String adminToken = field(login("admin@vaultbank.com", "Admin@123")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.role").value("ADMIN")), "$.accessToken");
        mvc.perform(get("/actuator/flyway").header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk());

        String customerToken = field(register(Applicant.random(LocalDate.of(1990, 1, 1))), "$.accessToken");
        mvc.perform(get("/actuator/flyway").header(HttpHeaders.AUTHORIZATION, bearer(customerToken)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.message").value("You do not have permission to access this resource"));
    }
}
