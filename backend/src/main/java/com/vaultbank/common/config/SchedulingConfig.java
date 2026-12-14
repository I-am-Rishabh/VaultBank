package com.vaultbank.common.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Turns on @Scheduled jobs (token cleanup now; FD maturity and EMI debits later).
 * Can be switched off with app.scheduling.enabled=false, e.g. on extra replicas.
 * With several instances, a distributed lock (ShedLock) would ensure each job runs once.
 * The jobs are also written to be idempotent, so a double run does no harm.
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "app.scheduling.enabled", havingValue = "true", matchIfMissing = true)
public class SchedulingConfig {
}
