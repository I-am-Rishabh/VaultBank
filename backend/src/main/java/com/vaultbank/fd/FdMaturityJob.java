package com.vaultbank.fd;

import com.vaultbank.audit.AuditAction;
import com.vaultbank.audit.AuditEntityType;
import com.vaultbank.audit.AuditEvent;
import com.vaultbank.audit.AuditService;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Limit;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Daily: settle every ACTIVE FD whose maturity date is on or before the business date.
 * "On or before" makes it self-healing: if the server was down for three days, the next run
 * catches up on all of them.
 * <p>
 * Deliberately NOT @Transactional: each FD gets its own transaction via FdMaturityService
 * (a separate bean, so the call goes through Spring's proxy; a self-call would skip it).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class FdMaturityJob {

    private static final int BATCH_SIZE = 100;

    private final FixedDepositRepository fdRepository;
    private final FdMaturityService maturityService;
    private final Clock clock;
    private final AuditService auditService;

    public record RunResult(LocalDate businessDate, int paidOut, int renewed, int failed) {
    }

    @Scheduled(cron = "${app.jobs.fd-maturity-cron}", zone = "${app.time-zone}")
    public void runDaily() {
        run(LocalDate.now(clock));
    }

    public RunResult run(LocalDate businessDate) {
        return run(businessDate, null);
    }

    /** @param triggeredBy the admin who ran it by hand, or null for the scheduler */
    public RunResult run(LocalDate businessDate, Long triggeredBy) {
        int paidOut = 0;
        int renewed = 0;
        int failed = 0;
        long afterId = 0;
        while (true) {
            List<Long> dueIds = fdRepository.findDueIds(businessDate, afterId, Limit.of(BATCH_SIZE));
            if (dueIds.isEmpty()) {
                break;
            }
            for (Long id : dueIds) {
                afterId = id; // keyset cursor: a failed FD is not retried in this run (no infinite loop)
                try {
                    switch (maturityService.settleIfDue(id, businessDate)) {
                        case PAID_OUT -> paidOut++;
                        case RENEWED -> renewed++;
                        case SKIPPED -> { }
                    }
                } catch (RuntimeException e) {
                    failed++;
                    log.error("FD maturity failed for fixed deposit id {}; will retry on the next run", id, e);
                }
            }
        }
        log.info("FD maturity run for {}: {} paid out, {} renewed, {} failed", businessDate, paidOut, renewed, failed);
        RunResult result = new RunResult(businessDate, paidOut, renewed, failed);
        auditService.record(AuditEvent.of(AuditAction.JOB_RUN, AuditEntityType.JOB, "FD_MATURITY")
                .by(triggeredBy).details(result.toString()));
        return result;
    }
}
