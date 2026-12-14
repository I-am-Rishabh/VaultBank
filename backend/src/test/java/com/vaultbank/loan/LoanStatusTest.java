package com.vaultbank.loan;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.EnumSet;
import java.util.Set;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

class LoanStatusTest {

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource({
            "APPLIED, UNDER_REVIEW", "APPLIED, APPROVED", "APPLIED, REJECTED",
            "UNDER_REVIEW, APPROVED", "UNDER_REVIEW, REJECTED",
            "APPROVED, DISBURSED",
            "DISBURSED, OVERDUE", "DISBURSED, CLOSED",
            "OVERDUE, DISBURSED", "OVERDUE, CLOSED"
    })
    void allowedTransitions(LoanStatus from, LoanStatus to) {
        assertThat(from.canTransitionTo(to)).isTrue();
    }

    @ParameterizedTest(name = "{0} -> {1} is refused")
    @CsvSource({
            "APPLIED, DISBURSED", "UNDER_REVIEW, DISBURSED", "APPROVED, REJECTED", "APPROVED, CLOSED",
            "REJECTED, APPROVED", "DISBURSED, APPROVED", "CLOSED, DISBURSED", "OVERDUE, REJECTED"
    })
    void forbiddenTransitions(LoanStatus from, LoanStatus to) {
        assertThat(from.canTransitionTo(to)).isFalse();
    }

    @ParameterizedTest
    @EnumSource(value = LoanStatus.class, names = {"REJECTED", "CLOSED"})
    void terminalStatesGoNowhere(LoanStatus terminal) {
        Set<LoanStatus> reachable = EnumSet.noneOf(LoanStatus.class);
        for (LoanStatus next : LoanStatus.values()) {
            if (terminal.canTransitionTo(next)) {
                reachable.add(next);
            }
        }
        assertThat(reachable).isEmpty();
    }

    @ParameterizedTest
    @EnumSource(LoanStatus.class)
    void noStatusTransitionsToItself(LoanStatus status) {
        assertThat(status.canTransitionTo(status)).isFalse();
    }
}
