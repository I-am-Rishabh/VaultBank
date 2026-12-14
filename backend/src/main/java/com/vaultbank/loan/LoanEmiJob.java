package com.vaultbank.loan;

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
 * Daily EMI auto-debit. Every installment due on or before the business date is collected, so
 * the job catches up after downtime and retries overdue EMIs every day until they are paid.
 * Not @Transactional: one transaction per loan, through LoanRepaymentService's proxy.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class LoanEmiJob {

    private static final int BATCH_SIZE = 100;

    private final LoanInstallmentRepository installmentRepository;
    private final LoanRepaymentService repaymentService;
    private final Clock clock;
    private final AuditService auditService;

    public record RunResult(LocalDate businessDate, int loansProcessed, int installmentsPaid, int installmentsMissed,
                            int loansClosed, int failed) {
    }

    @Scheduled(cron = "${app.jobs.loan-emi-cron}", zone = "${app.time-zone}")
    public void runDaily() {
        run(LocalDate.now(clock));
    }

    public RunResult run(LocalDate businessDate) {
        return run(businessDate, null);
    }

    /** @param triggeredBy the admin who ran it by hand, or null for the scheduler */
    public RunResult run(LocalDate businessDate, Long triggeredBy) {
        int processed = 0;
        int paid = 0;
        int missed = 0;
        int closed = 0;
        int failed = 0;
        long afterId = 0;
        while (true) {
            List<Long> loanIds = installmentRepository.findLoanIdsWithDueInstallments(businessDate, afterId,
                    Limit.of(BATCH_SIZE));
            if (loanIds.isEmpty()) {
                break;
            }
            for (Long id : loanIds) {
                afterId = id;
                try {
                    LoanRepaymentService.CollectionResult r = repaymentService.collectDue(id, businessDate);
                    if (!r.skipped()) {
                        processed++;
                        paid += r.installmentsPaid();
                        missed += r.installmentsMissed();
                        closed += r.closed() ? 1 : 0;
                    }
                } catch (RuntimeException e) {
                    failed++;
                    log.error("EMI collection failed for loan id {}; will retry on the next run", id, e);
                }
            }
        }
        log.info("EMI run for {}: {} loans, {} EMIs paid, {} missed, {} loans closed, {} failed",
                businessDate, processed, paid, missed, closed, failed);
        RunResult result = new RunResult(businessDate, processed, paid, missed, closed, failed);
        auditService.record(AuditEvent.of(AuditAction.JOB_RUN, AuditEntityType.JOB, "LOAN_EMI")
                .by(triggeredBy).details(result.toString()));
        return result;
    }
}
