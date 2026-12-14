package com.vaultbank.auth;

import java.time.Clock;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Deletes refresh tokens that expired more than a day ago, so the table doesn't grow forever.
 * The one-day grace keeps recently expired rows briefly for troubleshooting.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RefreshTokenCleanupJob {

    private static final Duration RETENTION_AFTER_EXPIRY = Duration.ofDays(1);

    private final RefreshTokenRepository repository;
    private final Clock clock;

    @Scheduled(cron = "${app.jobs.refresh-token-cleanup-cron}", zone = "${app.time-zone}")
    @Transactional
    public void purgeExpiredTokens() {
        int deleted = repository.deleteExpiredBefore(clock.instant().minus(RETENTION_AFTER_EXPIRY));
        log.info("Refresh token cleanup removed {} expired token(s)", deleted);
    }
}
