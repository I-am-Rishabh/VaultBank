package com.vaultbank;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * A real PostgreSQL in Docker for tests, with the same major version as docker-compose.
 * {@code @ServiceConnection} makes Spring Boot point the DataSource (and Flyway) at the container,
 * so no JDBC URLs are hard-coded. Spring's test context cache reuses one container
 * for every test class that shares this configuration.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgresContainer() {
        return new PostgreSQLContainer("postgres:17-alpine");
    }
}
