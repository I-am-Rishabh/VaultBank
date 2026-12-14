package com.vaultbank.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.vaultbank.common.exception.BusinessRuleException;
import com.vaultbank.user.User;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class AccountTest {

    private static Account newAccount() {
        User owner = User.newCustomer("A", "a@example.com", "9876543210", "ABCDE1234F",
                LocalDate.of(1990, 1, 1), BigDecimal.TEN, "hash");
        return Account.open(owner, AccountType.SAVINGS, "10000000017");
    }

    @Test
    void opensActiveWithZeroBalanceInInr() {
        Account account = newAccount();
        assertThat(account.getStatus()).isEqualTo(AccountStatus.ACTIVE);
        assertThat(account.getBalance()).isEqualTo(new BigDecimal("0.00"));
        assertThat(account.getCurrency()).isEqualTo("INR");
    }

    @Test
    void creditAndDebitMaintainScaleTwo() {
        Account account = newAccount();
        account.credit(new BigDecimal("100.5"));
        account.debit(new BigDecimal("0.25"));
        assertThat(account.getBalance()).isEqualTo(new BigDecimal("100.25"));
    }

    @Test
    void customerAccountCannotBeOverdrawn() {
        Account account = newAccount();
        account.credit(new BigDecimal("50.00"));
        assertThatThrownBy(() -> account.debit(new BigDecimal("50.01")))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage("Insufficient balance");
        assertThat(account.getBalance()).isEqualTo(new BigDecimal("50.00"));
    }

    @Test
    void debitingExactBalanceLeavesZero() {
        Account account = newAccount();
        account.credit(new BigDecimal("50.00"));
        account.debit(new BigDecimal("50.00"));
        assertThat(account.getBalance()).isEqualByComparingTo("0");
    }

    @Test
    void nonPositiveAmountsAreProgrammingErrors() {
        Account account = newAccount();
        assertThatIllegalArgumentException().isThrownBy(() -> account.credit(BigDecimal.ZERO));
        assertThatIllegalArgumentException().isThrownBy(() -> account.debit(new BigDecimal("-1")));
    }

    @Test
    void freezeAndUnfreezeFollowValidTransitionsOnly() {
        Account account = newAccount();
        account.freeze();
        assertThat(account.getStatus()).isEqualTo(AccountStatus.FROZEN);
        assertThatThrownBy(account::freeze).isInstanceOf(BusinessRuleException.class);
        account.unfreeze();
        assertThat(account.isActive()).isTrue();
        assertThatThrownBy(account::unfreeze).isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void customersCannotOpenInternalAccounts() {
        User owner = User.newCustomer("A", "a@example.com", "9876543210", "ABCDE1234F",
                LocalDate.of(1990, 1, 1), BigDecimal.TEN, "hash");
        assertThatIllegalArgumentException()
                .isThrownBy(() -> Account.open(owner, AccountType.INTERNAL, "INT-X"));
    }
}
