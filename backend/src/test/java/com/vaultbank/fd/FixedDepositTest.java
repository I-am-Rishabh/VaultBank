package com.vaultbank.fd;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.vaultbank.account.Account;
import com.vaultbank.account.AccountType;
import com.vaultbank.common.exception.BusinessRuleException;
import com.vaultbank.user.User;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class FixedDepositTest {

    private static final LocalDate START = LocalDate.of(2026, 1, 31);

    static FixedDeposit newFd(PayoutMode mode) {
        User owner = User.newCustomer("A", "a@example.com", "9876543210", "ABCDE1234F",
                LocalDate.of(1990, 1, 1), BigDecimal.TEN, "hash");
        Account savings = Account.open(owner, AccountType.SAVINGS, "10000000017");
        RateBreakdown rate = new RateBreakdown(new BigDecimal("7.00"), BigDecimal.ZERO, new BigDecimal("7.00"));
        return FixedDeposit.open("FD00000001", owner, savings, new BigDecimal("100000"), rate, 12, mode, START, null);
    }

    @Test
    void bookingFixesMaturityDateAndAmount() {
        FixedDeposit fd = newFd(PayoutMode.PAYOUT);
        assertThat(fd.getMaturityDate()).isEqualTo(LocalDate.of(2027, 1, 31));
        assertThat(fd.getMaturityAmount()).isEqualTo(new BigDecimal("107185.90"));
        assertThat(fd.interestAtMaturity()).isEqualTo(new BigDecimal("7185.90"));
        assertThat(fd.getStatus()).isEqualTo(FdStatus.ACTIVE);
    }

    @Test
    void endOfMonthStartDateClampsCorrectly() {
        // 31 Jan + 1 month = 28 Feb, the standard java.time rule
        assertThat(START.plusMonths(1)).isEqualTo(LocalDate.of(2026, 2, 28));
    }

    @Test
    void payoutRecordsAmountsAndCannotHappenTwice() {
        FixedDeposit fd = newFd(PayoutMode.PAYOUT);
        fd.payOutAtMaturity();

        assertThat(fd.getStatus()).isEqualTo(FdStatus.MATURED);
        assertThat(fd.getClosedOn()).isEqualTo(fd.getMaturityDate());
        assertThat(fd.getAmountPaid()).isEqualTo(new BigDecimal("107185.90"));
        assertThatThrownBy(fd::payOutAtMaturity).isInstanceOf(BusinessRuleException.class).hasMessageContaining("already MATURED");
    }

    @Test
    void prematureClosureIsOnlyPossibleBeforeMaturity() {
        FixedDeposit fd = newFd(PayoutMode.PAYOUT);
        assertThatThrownBy(() -> fd.closePrematurely(fd.getMaturityDate(), BigDecimal.ZERO))
                .isInstanceOf(BusinessRuleException.class);

        fd.closePrematurely(START.plusMonths(3), new BigDecimal("1234.5"));
        assertThat(fd.getStatus()).isEqualTo(FdStatus.PREMATURELY_CLOSED);
        assertThat(fd.getAmountPaid()).isEqualTo(new BigDecimal("101234.50"));
    }

    @Test
    void numbersAreZeroPadded() {
        assertThat(FixedDeposit.formatNumber(42)).isEqualTo("FD00000042");
    }
}
