package com.vaultbank.ledger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.vaultbank.account.Account;
import com.vaultbank.account.AccountRepository;
import com.vaultbank.account.AccountType;
import com.vaultbank.user.User;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class LedgerServiceTest {

    @Mock private AccountRepository accountRepository;
    @Mock private LedgerEntryRepository ledgerEntryRepository;

    private LedgerService ledger;
    private Account alice;
    private Account bob;

    @BeforeEach
    void setUp() {
        ledger = new LedgerService(accountRepository, ledgerEntryRepository);
        alice = account(1L, "500.00");
        bob = account(2L, "0.00");
    }

    private static Account account(long id, String balance) {
        User owner = User.newCustomer("X", "x@example.com", "9876543210", "ABCDE1234F",
                LocalDate.of(1990, 1, 1), BigDecimal.TEN, "hash");
        Account account = Account.open(owner, AccountType.SAVINGS, "1000000000" + id);
        ReflectionTestUtils.setField(account, "id", id);
        ReflectionTestUtils.setField(account, "balance", new BigDecimal(balance));
        return account;
    }

    @Test
    void postingMovesMoneyAndRecordsRunningBalances() {
        when(ledgerEntryRepository.saveAll(anyList())).thenAnswer(inv -> inv.getArgument(0));
        LockedAccounts locked = LockedAccounts.of(Map.of(1L, alice, 2L, bob));

        List<LedgerEntry> entries = ledger.post(null, locked,
                List.of(Leg.debit(1L, new BigDecimal("120.00")), Leg.credit(2L, new BigDecimal("120.00"))));

        assertThat(alice.getBalance()).isEqualTo(new BigDecimal("380.00"));
        assertThat(bob.getBalance()).isEqualTo(new BigDecimal("120.00"));
        assertThat(entries).extracting(LedgerEntry::getDirection).containsExactly(EntryDirection.DEBIT, EntryDirection.CREDIT);
        assertThat(entries).extracting(LedgerEntry::getBalanceAfter)
                .containsExactly(new BigDecimal("380.00"), new BigDecimal("120.00"));
    }

    @Test
    void multiLegPostingIsAllowedWhenBalanced() {
        LedgerService.requireBalanced(List.of(
                Leg.debit(1L, new BigDecimal("100.00")),
                Leg.credit(2L, new BigDecimal("60.00")),
                Leg.credit(3L, new BigDecimal("40.00"))));
    }

    @Test
    void unbalancedPostingIsRejectedBeforeTouchingBalances() {
        LockedAccounts locked = LockedAccounts.of(Map.of(1L, alice, 2L, bob));

        assertThatIllegalArgumentException().isThrownBy(() -> ledger.post(null, locked,
                        List.of(Leg.debit(1L, new BigDecimal("100.00")), Leg.credit(2L, new BigDecimal("99.99")))))
                .withMessageContaining("Unbalanced");
        assertThat(alice.getBalance()).isEqualTo(new BigDecimal("500.00"));
        verify(ledgerEntryRepository, never()).saveAll(anyList());
    }

    @Test
    void singleLegIsRejected() {
        assertThatIllegalArgumentException().isThrownBy(() ->
                LedgerService.requireBalanced(List.of(Leg.credit(1L, BigDecimal.TEN))));
    }

    @Test
    void postingToAnAccountThatWasNotLockedFails() {
        LockedAccounts onlyAlice = LockedAccounts.of(Map.of(1L, alice));

        assertThatIllegalStateException().isThrownBy(() -> ledger.post(null, onlyAlice,
                        List.of(Leg.debit(1L, BigDecimal.TEN), Leg.credit(2L, BigDecimal.TEN))))
                .withMessageContaining("not locked");
    }

    @Test
    void locksAreTakenInAscendingIdOrderWithoutDuplicates() {
        when(accountRepository.findByIdForUpdate(1L)).thenReturn(java.util.Optional.of(alice));
        when(accountRepository.findByIdForUpdate(2L)).thenReturn(java.util.Optional.of(bob));

        ledger.lockInOrder(List.of(2L, 1L, 2L));

        var inOrder = org.mockito.Mockito.inOrder(accountRepository);
        inOrder.verify(accountRepository).findByIdForUpdate(1L);
        inOrder.verify(accountRepository).findByIdForUpdate(2L);
        inOrder.verifyNoMoreInteractions();
    }
}
