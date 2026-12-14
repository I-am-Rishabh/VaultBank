package com.vaultbank.fd;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.vaultbank.audit.AuditService;
import com.vaultbank.account.AccountRef;
import com.vaultbank.account.AccountRepository;
import com.vaultbank.account.AccountType;
import com.vaultbank.common.exception.BusinessRuleException;
import com.vaultbank.common.idempotency.IdempotencyService;
import com.vaultbank.common.idempotency.IdempotentResult;
import com.vaultbank.fd.dto.FdQuoteResponse;
import com.vaultbank.fd.dto.OpenFdRequest;
import com.vaultbank.fd.dto.PrematureWithdrawalQuote;
import com.vaultbank.ledger.BankTransactionRepository;
import com.vaultbank.ledger.EntryDirection;
import com.vaultbank.ledger.LedgerService;
import com.vaultbank.ledger.Leg;
import com.vaultbank.ledger.SystemAccounts;
import com.vaultbank.user.User;
import com.vaultbank.user.UserRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class FdServiceTest {

    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    private static final LocalDate TODAY = LocalDate.of(2026, 7, 1);
    private static final Clock CLOCK = Clock.fixed(TODAY.atTime(10, 0).atZone(IST).toInstant(), IST);
    private static final FdProperties PROPS = new FdProperties(new BigDecimal("0.50"), new BigDecimal("1.00"));

    @Mock private FixedDepositRepository fdRepository;
    @Mock private AccountRepository accountRepository;
    @Mock private UserRepository userRepository;
    @Mock private BankTransactionRepository transactionRepository;
    @Mock private LedgerService ledgerService;
    @Mock private SystemAccounts systemAccounts;
    @Mock private IdempotencyService idempotencyService;
    @Mock private FdRateSlabRepository slabRepository;
    @Mock private AuditService auditService;

    private FdService service;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        FdRateService rateService = new FdRateService(slabRepository, PROPS, auditService);
        service = new FdService(fdRepository, accountRepository, userRepository, transactionRepository, ledgerService,
                systemAccounts, idempotencyService, rateService, PROPS, new FdMapper(), CLOCK, auditService);
        when(idempotencyService.execute(any(), any(), any(), any(), any(), any()))
                .thenAnswer(inv -> IdempotentResult.fresh(((Supplier<Object>) inv.getArgument(5)).get()));
        FdRateSlab slab = org.mockito.Mockito.mock(FdRateSlab.class);
        when(slab.getAnnualRate()).thenReturn(new BigDecimal("7.00"));
        when(slabRepository.findSlabFor(12)).thenReturn(Optional.of(slab));
    }

    private void givenUserBorn(long id, LocalDate dob) {
        User user = User.newCustomer("U", "u@example.com", "9876543210", "ABCDE1234F", dob, BigDecimal.TEN, "hash");
        ReflectionTestUtils.setField(user, "id", id);
        when(userRepository.findById(id)).thenReturn(Optional.of(user));
    }

    @Test
    void quoteForRegularCustomerUsesSlabRate() {
        givenUserBorn(1L, LocalDate.of(1990, 1, 1));

        FdQuoteResponse quote = service.quote(1L, new BigDecimal("100000"), 12);

        assertThat(quote.annualRate()).isEqualTo(new BigDecimal("7.00"));
        assertThat(quote.seniorCitizenBonus()).isEqualTo(new BigDecimal("0.00"));
        assertThat(quote.maturityAmount()).isEqualTo(new BigDecimal("107185.90"));
        assertThat(quote.maturityDate()).isEqualTo(TODAY.plusMonths(12));
    }

    @Test
    void seniorCitizenGetsHalfPercentExtra() {
        givenUserBorn(2L, TODAY.minusYears(60)); // turns 60 today

        FdQuoteResponse quote = service.quote(2L, new BigDecimal("100000"), 12);

        assertThat(quote.baseRate()).isEqualTo(new BigDecimal("7.00"));
        assertThat(quote.seniorCitizenBonus()).isEqualTo(new BigDecimal("0.50"));
        assertThat(quote.annualRate()).isEqualTo(new BigDecimal("7.50"));
        assertThat(quote.interestEarned()).isGreaterThan(new BigDecimal("7185.90"));
    }

    @Test
    void tenureWithoutConfiguredSlabIsRejected() {
        givenUserBorn(1L, LocalDate.of(1990, 1, 1));
        assertThatThrownBy(() -> service.quote(1L, new BigDecimal("5000"), 18))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("No FD interest rate");
    }

    @Test
    void fdCannotBeFundedFromCurrentAccount() {
        when(accountRepository.findRefById(5L)).thenReturn(Optional.of(new AccountRef(5L, 1L, AccountType.CURRENT, "X")));

        assertThatThrownBy(() -> service.open(1L,
                new OpenFdRequest(5L, new BigDecimal("5000"), 12, PayoutMode.PAYOUT), "k"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("savings account");
        verify(ledgerService, never()).post(any(), any(), any());
    }

    @Test
    void prematureWithdrawalEarnsBookedRateMinusOnePercentForTimeHeld() {
        FixedDeposit fd = FixedDepositTest.newFd(PayoutMode.PAYOUT); // 1 lakh at 7.00%, started 2026-01-31

        PrematureWithdrawalQuote quote = service.priceWithdrawal(fd, LocalDate.of(2026, 7, 31)); // exactly 6 months

        assertThat(quote.effectiveRate()).isEqualByComparingTo("6.00");
        assertThat(quote.interest()).isEqualTo(new BigDecimal("3022.50"));
        assertThat(quote.payoutAmount()).isEqualTo(new BigDecimal("103022.50"));
        assertThat(quote.daysHeld()).isEqualTo(181);
    }

    @Test
    void payoutLegsSkipZeroInterestAndStayBalanced() {
        List<Leg> legs = FdService.payoutLegs(1L, 2L, 3L, new BigDecimal("5000.00"), BigDecimal.ZERO);
        assertThat(legs).extracting(Leg::accountId).containsExactly(1L, 3L);

        List<Leg> withInterest = FdService.payoutLegs(1L, 2L, 3L, new BigDecimal("5000.00"), new BigDecimal("12.34"));
        assertThat(withInterest).extracting(Leg::direction)
                .containsExactly(EntryDirection.DEBIT, EntryDirection.DEBIT, EntryDirection.CREDIT);
        assertThat(withInterest.get(2).amount()).isEqualTo(new BigDecimal("5012.34"));
    }
}
