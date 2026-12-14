package com.vaultbank.loan;

import java.util.EnumSet;
import java.util.Set;

/**
 * Loan lifecycle as an explicit state machine. Every status change goes through
 * {@link #canTransitionTo}; anything not listed here is refused.
 * <pre>
 *   APPLIED ──► UNDER_REVIEW ──► APPROVED ──► DISBURSED ◄──► OVERDUE
 *      │              │              ▲            │             │
 *      ├──────────────┼──────────────┘            ▼             ▼
 *      └──► REJECTED ◄┘                         CLOSED ◄────────┘
 * </pre>
 * APPLIED goes straight to APPROVED (auto-approve) or REJECTED (auto-reject) when no human is needed.
 */
public enum LoanStatus {
    APPLIED, UNDER_REVIEW, APPROVED, REJECTED, DISBURSED, OVERDUE, CLOSED;

    /** Statuses whose EMI counts toward the customer's existing obligations (FOIR). */
    public static final Set<LoanStatus> COMMITTED = EnumSet.of(UNDER_REVIEW, APPROVED, DISBURSED, OVERDUE);

    /** Statuses in which money is owed. */
    public static final Set<LoanStatus> RUNNING = EnumSet.of(DISBURSED, OVERDUE);

    public boolean canTransitionTo(LoanStatus next) {
        return switch (this) {
            case APPLIED -> next == UNDER_REVIEW || next == APPROVED || next == REJECTED;
            case UNDER_REVIEW -> next == APPROVED || next == REJECTED;
            case APPROVED -> next == DISBURSED;
            case DISBURSED -> next == OVERDUE || next == CLOSED;
            case OVERDUE -> next == DISBURSED || next == CLOSED;
            case REJECTED, CLOSED -> false;
        };
    }

    public boolean isRunning() {
        return RUNNING.contains(this);
    }
}
