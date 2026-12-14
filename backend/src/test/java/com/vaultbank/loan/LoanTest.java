package com.vaultbank.loan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.vaultbank.account.Account;
import com.vaultbank.account.AccountType;
import com.vaultbank.common.exception.BusinessRuleException;
import com.vaultbank.credit.RiskBand;
import com.vaultbank.loan.EligibilityDecision.Outcome;
import com.vaultbank.user.User;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class LoanTest {

    private static final Instant NOW = Instant.parse("2026-07-01T05:00:00Z");
    private static final LocalDate TODAY = LocalDate.of(2026, 7, 1);

    static Loan newLoan(Outcome outcome) {
        User user = User.newCustomer("A", "a@example.com", "9876543210", "ABCDE0780F", LocalDate.of(1990, 1, 1),
                new BigDecimal("100000.00"), "hash");
        Account account = Account.open(user, AccountType.SAVINGS, "10000000017");
        EligibilityDecision decision = outcome == Outcome.REJECT
                ? new EligibilityDecision(outcome, RiskBand.POOR, null, null, null, BigDecimal.ZERO, List.of("too low"))
                : new EligibilityDecision(outcome, RiskBand.EXCELLENT, new BigDecimal("12.00"),
                new BigDecimal("8884.88"), new BigDecimal("0.0888"), new BigDecimal("2000000.00"),
                outcome == Outcome.MANUAL_REVIEW ? List.of("needs review") : List.of());
        return Loan.apply("LN00000001", user, LoanType.PERSONAL, account, new BigDecimal("100000"), 12, 780,
                BigDecimal.ZERO, decision, NOW);
    }

    @Test
    void applicationOutcomeSetsTheInitialStatus() {
        Loan approved = newLoan(Outcome.AUTO_APPROVE);
        assertThat(approved.getStatus()).isEqualTo(LoanStatus.APPROVED);
        assertThat(approved.getDecidedAt()).isEqualTo(NOW);
        assertThat(approved.getDecidedById()).isNull(); // decided by the system

        assertThat(newLoan(Outcome.MANUAL_REVIEW).getStatus()).isEqualTo(LoanStatus.UNDER_REVIEW);

        Loan rejected = newLoan(Outcome.REJECT);
        assertThat(rejected.getStatus()).isEqualTo(LoanStatus.REJECTED);
        assertThat(rejected.getDecisionReason()).isEqualTo("too low");
    }

    @Test
    void onlyLoansUnderReviewCanBeApprovedOrRejectedByAnOfficer() {
        Loan review = newLoan(Outcome.MANUAL_REVIEW);
        review.approve(1L, "ok", NOW);
        assertThat(review.getStatus()).isEqualTo(LoanStatus.APPROVED);
        assertThat(review.getDecidedById()).isEqualTo(1L);
        assertThatThrownBy(() -> review.reject(1L, "changed my mind", NOW))
                .isInstanceOf(BusinessRuleException.class).hasMessageContaining("cannot be rejected");

        assertThatThrownBy(() -> newLoan(Outcome.AUTO_APPROVE).approve(1L, "x", NOW))
                .isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void disbursalNeedsApprovalAndSetsOutstandingPrincipal() {
        assertThatThrownBy(() -> newLoan(Outcome.MANUAL_REVIEW).disburse(TODAY))
                .isInstanceOf(BusinessRuleException.class).hasMessageContaining("cannot be accepted");
        Loan loan = newLoan(Outcome.AUTO_APPROVE);
        loan.disburse(TODAY);
        assertThat(loan.getStatus()).isEqualTo(LoanStatus.DISBURSED);
        assertThat(loan.getOutstandingPrincipal()).isEqualByComparingTo("100000.00");
        assertThatThrownBy(() -> loan.disburse(TODAY)).isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void overdueRoundTripAndClosure() {
        Loan loan = newLoan(Outcome.AUTO_APPROVE);
        loan.disburse(TODAY);
        loan.markOverdue();
        loan.markOverdue(); // idempotent
        assertThat(loan.getStatus()).isEqualTo(LoanStatus.OVERDUE);
        loan.markCurrent();
        assertThat(loan.getStatus()).isEqualTo(LoanStatus.DISBURSED);

        assertThatThrownBy(() -> loan.close(TODAY)).hasMessageContaining("still has principal outstanding");
        assertThatThrownBy(() -> loan.repayPrincipal(new BigDecimal("100000.01"))).isInstanceOf(IllegalStateException.class);
        loan.repayPrincipal(new BigDecimal("100000.00"));
        loan.close(TODAY);
        assertThat(loan.getStatus()).isEqualTo(LoanStatus.CLOSED);
        assertThat(loan.getClosedOn()).isEqualTo(TODAY);
    }

    @Test
    void lateFeeIsChargedOncePerInstallment() {
        Loan loan = newLoan(Outcome.AUTO_APPROVE);
        LoanInstallment installment = LoanInstallment.of(loan, new ScheduledInstallment(1, TODAY.plusMonths(1),
                new BigDecimal("8884.88"), new BigDecimal("7884.88"), new BigDecimal("1000.00"), new BigDecimal("92115.12")));
        assertThat(installment.amountDue()).isEqualByComparingTo("8884.88");

        assertThat(installment.markMissed(new BigDecimal("500"))).isTrue();
        assertThat(installment.markMissed(new BigDecimal("500"))).isFalse();
        assertThat(installment.getStatus()).isEqualTo(InstallmentStatus.OVERDUE);
        assertThat(installment.amountDue()).isEqualByComparingTo("9384.88");

        installment.markPaid(TODAY, 42L);
        assertThat(installment.getStatus()).isEqualTo(InstallmentStatus.PAID);
        assertThat(installment.markMissed(new BigDecimal("500"))).isFalse();
    }
}
