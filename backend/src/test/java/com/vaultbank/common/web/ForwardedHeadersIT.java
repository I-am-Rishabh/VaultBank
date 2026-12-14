package com.vaultbank.common.web;

import com.vaultbank.TestData;
import com.vaultbank.TestcontainersConfiguration;
import com.vaultbank.auth.dto.RegisterRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The proxy setup that docker compose runs: nginx in front, forward-headers-strategy=native.
 * MockMvc bypasses Tomcat (and its RemoteIpValve), so this test talks HTTP to a real port.
 * The test client connects from 127.0.0.1, which Tomcat treats as a trusted internal proxy,
 * exactly like the nginx container on the private Docker network.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "server.forward-headers-strategy=native")
@Import(TestcontainersConfiguration.class)
class ForwardedHeadersIT {

    private static final ParameterizedTypeReference<Map<String, Object>> JSON = new ParameterizedTypeReference<>() { };

    @Value("${local.server.port}")
    private int port;

    private RestClient http;

    @BeforeEach
    void setUp() {
        http = RestClient.builder().baseUrl("http://localhost:" + port + "/api/v1").build();
    }

    @Test
    void auditLogRecordsTheClientIpForwardedByTheTrustedProxy() {
        long userId = register("203.0.113.7");

        assertThat(registrationIp(userId)).isEqualTo("203.0.113.7");
    }

    @Test
    void ipsPrependedByTheClientAreIgnored() {
        // The client sent "X-Forwarded-For: 198.51.100.9" hoping to be logged as that address; a proxy
        // that appends (instead of overwriting) passes it on. Tomcat walks the list from the right and
        // stops at the first address that is not a trusted proxy: the one the proxy actually saw.
        long userId = register("198.51.100.9, 203.0.113.7");

        assertThat(registrationIp(userId)).isEqualTo("203.0.113.7");
    }

    @Test
    void absoluteUrlsUseTheHostAndSchemeTheClientSaw() {
        Map<String, Object> apiDocs = RestClient.create().get()
                .uri("http://localhost:" + port + "/v3/api-docs")
                .header("X-Forwarded-Proto", "https")
                .header("X-Forwarded-Host", "bank.example.com")
                .header("X-Forwarded-Port", "443")
                .retrieve().body(JSON);

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> servers = (List<Map<String, Object>>) apiDocs.get("servers");
        assertThat(servers).extracting(s -> s.get("url")).contains("https://bank.example.com");
    }

    private long register(String forwardedFor) {
        RegisterRequest registration = TestData.randomRegistration();
        Map<String, Object> auth = http.post().uri("/auth/register")
                .header("X-Forwarded-For", forwardedFor)
                .contentType(MediaType.APPLICATION_JSON)
                .body(registration)
                .retrieve().body(JSON);
        @SuppressWarnings("unchecked")
        Map<String, Object> user = (Map<String, Object>) auth.get("user");
        return ((Number) user.get("id")).longValue();
    }

    private String registrationIp(long userId) {
        Map<String, Object> admin = http.post().uri("/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("email", "admin@vaultbank.com", "password", "Admin@123"))
                .retrieve().body(JSON);
        Map<String, Object> page = http.get()
                .uri("/admin/audit-logs?action=REGISTER&actorId={id}", userId)
                .header("Authorization", "Bearer " + admin.get("accessToken"))
                .retrieve().body(JSON);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> content = (List<Map<String, Object>>) page.get("content");
        assertThat(content).hasSize(1);
        return (String) content.getFirst().get("ipAddress");
    }
}
