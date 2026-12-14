package com.vaultbank.loan;

import com.vaultbank.audit.AuditAction;
import com.vaultbank.audit.AuditEntityType;
import com.vaultbank.audit.AuditEvent;
import com.vaultbank.audit.AuditService;
import com.vaultbank.common.exception.ResourceNotFoundException;
import com.vaultbank.common.web.PageResponse;
import com.vaultbank.common.web.Pageables;
import com.vaultbank.loan.dto.LoanResponse;
import java.time.Clock;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Loan-officer decisions on UNDER_REVIEW applications. Approval does not move money: the
 * customer still sees the schedule and accepts, which disburses.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LoanReviewService {

    private static final Set<String> SORTABLE = Set.of("createdAt", "principal");
    private static final Sort DEFAULT_SORT = Sort.by(Sort.Direction.ASC, "createdAt"); // oldest first: FIFO queue

    private final LoanRepository loanRepository;
    private final LoanMapper mapper;
    private final Clock clock;
    private final AuditService auditService;

    @Transactional(readOnly = true)
    public PageResponse<LoanResponse> byStatus(LoanStatus status, Pageable pageable) {
        return PageResponse.from(loanRepository.findByStatus(status, Pageables.sanitize(pageable, SORTABLE, DEFAULT_SORT)),
                mapper::toResponse);
    }

    @Transactional
    public LoanResponse approve(Long loanId, Long adminId, String remarks) {
        Loan loan = lock(loanId);
        loan.approve(adminId, remarks, clock.instant());
        log.info("Admin {} approved loan {}", adminId, loan.getLoanNumber());
        auditService.record(AuditEvent.of(AuditAction.LOAN_APPROVED, AuditEntityType.LOAN, loan.getLoanNumber())
                .by(adminId).amount(loan.getPrincipal()).details(remarks));
        return mapper.toResponse(loan);
    }

    @Transactional
    public LoanResponse reject(Long loanId, Long adminId, String remarks) {
        Loan loan = lock(loanId);
        loan.reject(adminId, remarks, clock.instant());
        log.info("Admin {} rejected loan {}", adminId, loan.getLoanNumber());
        auditService.record(AuditEvent.of(AuditAction.LOAN_REJECTED, AuditEntityType.LOAN, loan.getLoanNumber())
                .by(adminId).amount(loan.getPrincipal()).details(remarks));
        return mapper.toResponse(loan);
    }

    /** Row lock: two officers deciding the same loan at once are serialised; the second sees the new status. */
    private Loan lock(Long loanId) {
        return loanRepository.findByIdForUpdate(loanId).orElseThrow(() -> new ResourceNotFoundException("Loan", loanId));
    }
}
