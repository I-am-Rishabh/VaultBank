package com.vaultbank.transaction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.vaultbank.audit.AuditService;
import com.vaultbank.account.Account;
import com.vaultbank.account.AccountRef;
import com.vaultbank.account.AccountRepository;
import com.vaultbank.account.AccountType;
import com.vaultbank.common.exception.BusinessRuleException;
import com.vaultbank.common.exception.ResourceNotFoundException;
import com.vaultbank.common.idempotency.IdempotencyService;
import com.vaultbank.common.idempotency.IdempotentResult;
import com.vaultbank.ledger.BankTransaction;
import com.vaultbank.ledger.BankTransactionRepository;
import com.vaultbank.ledger.EntryDirection;
import com.vaultbank.ledger.LedgerService;
import com.vaultbank.ledger.Leg;
import com.vaultbank.ledger.LockedAccounts;
import com.vaultbank.ledger.SystemAccount;
import com.vaultbank.ledger.SystemAccounts;
import com.vaultbank.ledger.TransactionStatus;
import com.vaultbank.transaction.dto.DepositRequest;
import com.vaultbank.transaction.dto.TransactionResponse;
import com.vaultbank.transaction.dto.TransferRequest;
import com.vaultbank.user.User;
import com.vaultbank.user.UserRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.util.ReflectionTestUtils;

/** Business rules of money movements, with the ledger, locks and idempotency mocked out. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT) // shared stubs in setUp are not used by every test
class TransactionServiceTest {

    private static final Long ME = 10L;
    private static final Long OTHER = 20L;
    private static final Long CASH = 1L;
    private static final Long HOLD = 2L;
    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-06-15T06:30:00Z"), IST);

    @Mock private AuditService auditService;
    @Mock private AccountRepository accountRepository;
    @Mock private UserRepository userRepository;
    @Mock private BankTransactionRepository transactionRepository;
    @Mock private LedgerService ledgerService;
    @Mock private SystemAccounts systemAccounts;
    @Mock private IdempotencyService idempotencyService;

    private final Map<Long, Account> accounts = new HashMap<>();
    private TransactionService service;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        service = new TransactionService(accountRepository, userRepository, transactionRepository, ledgerService,
                systemAccounts, idempotencyService,
                new TransactionProperties(new BigDecimal("200000.00"), new BigDecimal("100000.00")),
                new TransactionMapper(), CLOCK, auditService);

        // Idempotency: just run the action
        when(idempotencyService.execute(any(), any(), any(), any(), any(), any()))
                .thenAnswer(inv -> IdempotentResult.fresh(((Supplier<Object>) inv.getArgument(5)).get()));
        when(systemAccounts.idOf(SystemAccount.CASH)).thenReturn(CASH);
        when(systemAccounts.idOf(SystemAccount.TRANSFER_HOLD)).thenReturn(HOLD);
        when(ledgerService.lockInOrder(anyCollection())).thenAnswer(inv -> {
            Map<Long, Account> locked = new HashMap<>();
            for (Long id : (Collection<Long>) inv.getArgument(0)) {
                if (accounts.containsKey(id)) {
                    locked.put(id, accounts.get(id));
                }
            }
            return LockedAccounts.of(locked);
        });
        when(transactionRepository.save(any(BankTransaction.class))).thenAnswer(inv -> inv.getArgument(0));
        when(transactionRepository.sumThirdPartyTransfersSince(any(), any(), any(), any())).thenReturn(BigDecimal.ZERO);
        when(userRepository.findByIdForUpdate(ME)).thenReturn(Optional.of(user(ME)));
    }

    // ---------- fixtures ----------

    private static User user(Long id) {
        User user = User.newCustomer("U" + id, id + "@example.com", "9876543210", "ABCDE1234F",
                LocalDate.of(1990, 1, 1), BigDecimal.TEN, "hash");
        ReflectionTestUtils.setField(user, "id", id);
        return user;
    }

    private Account givenAccount(Long id, Long ownerId, String balance) {
        String number = "AC" + id;
        Account account = Account.open(user(ownerId), AccountType.SAVINGS, number);
        ReflectionTestUtils.setField(account, "id", id);
        ReflectionTestUtils.setField(account, "balance", new BigDecimal(balance));
        accounts.put(id, account);
        AccountRef ref = new AccountRef(id, ownerId, AccountType.SAVINGS, number);
        when(accountRepository.findRefById(id)).thenReturn(Optional.of(ref));
        when(accountRepository.findRefByAccountNumber(number)).thenReturn(Optional.of(ref));
        return account;
    }

    private TransactionResponse transfer(Long fromId, String toNumber, String amount) {
        return service.transfer(ME, new TransferRequest(fromId, toNumber, new BigDecimal(amount), null), "key-1").value();
    }

    @SuppressWarnings("unchecked")
    private List<Leg> postedLegs() {
        ArgumentCaptor<List<Leg>> legs = ArgumentCaptor.forClass(List.class);
        verify(ledgerService).post(any(), any(), legs.capture());
        return legs.getValue();
    }

    @SuppressWarnings("unchecked")
    private Collection<Long> lockedIds() {
        ArgumentCaptor<Collection<Long>> ids = ArgumentCaptor.forClass(Collection.class);
        verify(ledgerService).lockInOrder(ids.capture());
        return ids.getValue();
    }

    // ---------- transfers ----------

    @Test
    void ownAccountTransferIsExemptFromLimitAndReview() {
        givenAccount(100L, ME, "500000.00");
        givenAccount(101L, ME, "0.00");

        TransactionResponse response = transfer(100L, "AC101", "300000.00");

        assertThat(response.status()).isEqualTo(TransactionStatus.COMPLETED);
        assertThat(response.flaggedForReview()).isFalse();
        verify(userRepository, never()).findByIdForUpdate(any());
        assertThat(postedLegs()).containsExactly(
                Leg.debit(100L, new BigDecimal("300000.00")), Leg.credit(101L, new BigDecimal("300000.00")));
    }

    @Test
    void thirdPartyTransferAtThresholdCompletesImmediately() {
        givenAccount(100L, ME, "500000.00");
        givenAccount(200L, OTHER, "0.00");

        TransactionResponse response = transfer(100L, "AC200", "100000.00");

        assertThat(response.status()).isEqualTo(TransactionStatus.COMPLETED);
        assertThat(lockedIds()).containsExactlyInAnyOrder(100L, 200L);
        assertThat(postedLegs()).extracting(Leg::accountId).containsExactly(100L, 200L);
    }

    @Test
    void thirdPartyTransferAboveThresholdIsDebitedAndHeldInSuspense() {
        givenAccount(100L, ME, "500000.00");
        givenAccount(200L, OTHER, "0.00");

        TransactionResponse response = transfer(100L, "AC200", "100000.01");

        assertThat(response.status()).isEqualTo(TransactionStatus.PENDING_REVIEW);
        assertThat(response.flaggedForReview()).isTrue();
        assertThat(lockedIds()).as("hold account joins the ordered lock set").contains(HOLD);
        assertThat(postedLegs()).containsExactly(
                Leg.debit(100L, new BigDecimal("100000.01")), Leg.credit(HOLD, new BigDecimal("100000.01")));
    }

    @Test
    void dailyLimitCountsEarlierTransfersToday() {
        givenAccount(100L, ME, "500000.00");
        givenAccount(200L, OTHER, "0.00");
        when(transactionRepository.sumThirdPartyTransfersSince(any(), any(), any(), any()))
                .thenReturn(new BigDecimal("150000.00"));

        assertThatThrownBy(() -> transfer(100L, "AC200", "50000.01"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("Daily transfer limit")
                .hasMessageContaining("remaining today: INR 50000.00");
        verify(ledgerService, never()).post(any(), any(), any());
    }

    @Test
    void transferUpToRemainingLimitIsAllowed() {
        givenAccount(100L, ME, "500000.00");
        givenAccount(200L, OTHER, "0.00");
        when(transactionRepository.sumThirdPartyTransfersSince(any(), any(), any(), any()))
                .thenReturn(new BigDecimal("150000.00"));

        assertThat(transfer(100L, "AC200", "50000.00").status()).isEqualTo(TransactionStatus.COMPLETED);
    }

    @Test
    void insufficientBalanceIsRejected() {
        givenAccount(100L, ME, "100.00");
        givenAccount(200L, OTHER, "0.00");

        assertThatThrownBy(() -> transfer(100L, "AC200", "100.01"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("Insufficient balance");
        verify(ledgerService, never()).post(any(), any(), any());
    }

    @Test
    void frozenBeneficiaryCannotReceive() {
        givenAccount(100L, ME, "1000.00");
        givenAccount(200L, OTHER, "0.00").freeze();

        assertThatThrownBy(() -> transfer(100L, "AC200", "10.00"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("FROZEN");
    }

    @Test
    void frozenSourceCannotSend() {
        givenAccount(100L, ME, "1000.00").freeze();
        givenAccount(200L, OTHER, "0.00");

        assertThatThrownBy(() -> transfer(100L, "AC200", "10.00"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("not allowed from this account");
    }

    @Test
    void sameSourceAndDestinationIsRejected() {
        givenAccount(100L, ME, "1000.00");

        assertThatThrownBy(() -> transfer(100L, "AC100", "10.00"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("must be different");
    }

    @Test
    void cannotSpendFromSomeoneElsesAccount() {
        givenAccount(200L, OTHER, "1000.00");
        givenAccount(201L, OTHER, "0.00");

        assertThatThrownBy(() -> transfer(200L, "AC201", "10.00"))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void internalAccountsAreNotValidBeneficiaries() {
        givenAccount(100L, ME, "1000.00");
        when(accountRepository.findRefByAccountNumber("INT-HOLD"))
                .thenReturn(Optional.of(new AccountRef(HOLD, null, AccountType.INTERNAL, "INT-HOLD")));

        assertThatThrownBy(() -> transfer(100L, "INT-HOLD", "10.00"))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Beneficiary account not found");
    }

    // ---------- deposits ----------

    @Test
    void depositDebitsCashVaultAndCreditsCustomer() {
        givenAccount(100L, ME, "0.00");

        service.deposit(ME, new DepositRequest(100L, new BigDecimal("2500.5"), " Salary "), "key-2");

        List<Leg> legs = postedLegs();
        assertThat(legs).extracting(Leg::accountId).containsExactly(CASH, 100L);
        assertThat(legs).extracting(Leg::direction).containsExactly(EntryDirection.DEBIT, EntryDirection.CREDIT);
        assertThat(legs).extracting(Leg::amount).containsOnly(new BigDecimal("2500.50"));
    }
}
