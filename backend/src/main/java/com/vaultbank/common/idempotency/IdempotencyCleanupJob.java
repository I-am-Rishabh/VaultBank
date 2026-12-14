package com.vaultbank.common.idempotency;

import java.time.Clock;
import java.time.Duration;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Keys only need to outlive a client's retry window; older ones are purged daily. */
@Slf4j
@Component
public class IdempotencyCleanupJob {

    private final IdempotencyRepository repository;
    private final Clock clock;
    private final Duration retention;

    public IdempotencyCleanupJob(IdempotencyRepository repository, Clock clock,
                                 @Value("${app.idempotency.retention:24h}") Duration retention) {
        this.repository = repository;
        this.clock = clock;
        this.retention = retention;
    }

    @Scheduled(cron = "${app.jobs.idempotency-cleanup-cron}", zone = "${app.time-zone}")
    @Transactional
    public void purgeExpiredKeys() {
        int deleted = repository.deleteCreatedBefore(clock.instant().minus(retention));
        log.info("Idempotency cleanup removed {} key(s)", deleted);
    }
}
