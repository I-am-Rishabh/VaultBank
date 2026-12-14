package com.vaultbank.common.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Demo-only switches. {@code timeTravelEnabled} lets an admin run a scheduled job (FD maturity,
 * loan EMI collection) for a FUTURE business date, to show months of lifecycle in minutes.
 * Off by default; never enable it in production.
 */
@ConfigurationProperties(prefix = "app.demo")
public record DemoProperties(boolean timeTravelEnabled) {
}
