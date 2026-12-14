package com.vaultbank;

import org.springframework.boot.SpringApplication;

/**
 * Runs the app against a throw-away Testcontainers Postgres, with no docker-compose and no .env:
 * {@code ./mvnw spring-boot:test-run}
 */
public class TestVaultBankApplication {

    public static void main(String[] args) {
        SpringApplication.from(VaultBankApplication::main)
                .with(TestcontainersConfiguration.class)
                .run(args);
    }
}
