package com.vaultbank;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Smoke test of the full application against real PostgreSQL:
 * context starts, Flyway migrates, Hibernate validates, and the infrastructure endpoints respond.
 */
class ApplicationIT extends AbstractIntegrationTest {

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void flywayAppliedAllMigrations() {
        Integer applied = jdbc.queryForObject(
                "SELECT count(*) FROM flyway_schema_history WHERE version IN ('1','2','3') AND success", Integer.class);
        assertThat(applied).isEqualTo(3);

        Long first = jdbc.queryForObject("SELECT nextval('account_number_seq')", Long.class);
        assertThat(first).isGreaterThanOrEqualTo(1_000_000_001L);
    }

    @Test
    void adminIsSeeded() {
        String role = jdbc.queryForObject("SELECT role FROM users WHERE email = 'admin@vaultbank.com'", String.class);
        assertThat(role).isEqualTo("ADMIN");
    }

    @Test
    void healthIsPublicAndUp() throws Exception {
        mvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    void systemInfoIsPublic() throws Exception {
        mvc.perform(get("/api/v1/system/info"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("VaultBank"))
                .andExpect(jsonPath("$.businessTimeZone").value("Asia/Kolkata"));
    }

    @Test
    void openApiDocumentIsPublicAndDeclaresJwtScheme() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.components.securitySchemes.bearerAuth.scheme").value("bearer"));
    }

    @Test
    void unknownRouteDoesNotRevealExistenceToAnonymousCallers() throws Exception {
        mvc.perform(get("/api/v1/does-not-exist"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.path").value("/api/v1/does-not-exist"));
    }
}
