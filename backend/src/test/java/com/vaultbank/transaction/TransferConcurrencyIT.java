package com.vaultbank.transaction;

import static org.assertj.core.api.Assertions.assertThat;

import com.vaultbank.AbstractIntegrationTest;
import com.vaultbank.account.dto.AccountResponse;
import com.vaultbank.common.exception.BusinessRuleException;
import com.vaultbank.transaction.dto.TransactionResponse;
import com.vaultbank.transaction.dto.TransferRequest;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/**
 * Hammers the real transfer path (service, @Transactional, PostgreSQL row locks) from many threads.
 * <p>
 * Transfers go in BOTH directions between the same accounts, the classic deadlock setup.
 * Without ascending-id lock ordering, PostgreSQL would detect deadlocks and abort some of them
 * (surfacing here as unexpected exceptions). Without row locks, concurrent read-modify-write
 * would lose updates, and money would be created or destroyed, so the totals would not reconcile.
 */
class TransferConcurrencyIT extends AbstractIntegrationTest {

    private static final int ACCOUNTS = 4;
    private static final int TRANSFERS = 100;
    private static final String OPENING_BALANCE = "10000.00";

    private enum Outcome { SUCCEEDED, REJECTED_INSUFFICIENT_FUNDS }

    private record Party(Customer customer, AccountResponse account) {
    }

    @Test
    void hundredParallelTransfersPreserveMoneyAndReconcileWithLedger() throws Exception {
        List<Party> parties = new ArrayList<>();
        for (int i = 0; i < ACCOUNTS; i++) {
            Customer customer = newCustomer();
            AccountResponse account = openSavings(customer);
            deposit(customer, account, OPENING_BALANCE);
            parties.add(new Party(customer, account));
        }
        BigDecimal totalBefore = totalBalance(parties);

        ExecutorService pool = Executors.newFixedThreadPool(16);
        CountDownLatch startGate = new CountDownLatch(1); // release all threads at once for maximum contention
        List<Future<Outcome>> futures = new ArrayList<>();
        for (int i = 0; i < TRANSFERS; i++) {
            ThreadLocalRandom random = ThreadLocalRandom.current();
            Party from = parties.get(random.nextInt(ACCOUNTS));
            Party to = parties.get((parties.indexOf(from) + 1 + random.nextInt(ACCOUNTS - 1)) % ACCOUNTS);
            // up to 4,000 each: large enough that some transfers must fail for lack of funds
            BigDecimal amount = BigDecimal.valueOf(random.nextLong(100_00, 4_000_00), 2);
            futures.add(pool.submit((Callable<Outcome>) () -> {
                startGate.await();
                try {
                    transactionService.transfer(from.customer().id(),
                            new TransferRequest(from.account().id(), to.account().accountNumber(), amount, "load test"),
                            UUID.randomUUID().toString());
                    return Outcome.SUCCEEDED;
                } catch (BusinessRuleException e) {
                    assertThat(e.getMessage()).startsWith("Insufficient balance");
                    return Outcome.REJECTED_INSUFFICIENT_FUNDS;
                }
            }));
        }
        startGate.countDown();

        // Any deadlock, lock timeout or other unexpected exception fails the test here (ExecutionException)
        List<Outcome> outcomes = new ArrayList<>();
        for (Future<Outcome> future : futures) {
            outcomes.add(future.get(60, TimeUnit.SECONDS));
        }
        pool.shutdown();

        long succeeded = outcomes.stream().filter(o -> o == Outcome.SUCCEEDED).count();
        assertThat(succeeded).as("some transfers must succeed").isPositive();
        assertThat(outcomes).hasSize(TRANSFERS);

        // 1. No money created or destroyed between the participants
        assertThat(totalBalance(parties)).isEqualByComparingTo(totalBefore);
        // 2. Nobody went negative
        parties.forEach(p -> assertThat(balanceOf(p.account().id())).isNotNegative());
        // 3. Exactly one journal per successful transfer
        String ids = parties.stream().map(p -> p.account().id().toString()).collect(Collectors.joining(","));
        Long journals = jdbc.queryForObject(
                "SELECT count(*) FROM transactions WHERE transaction_type = 'TRANSFER' AND source_account_id IN (" + ids + ")",
                Long.class);
        assertThat(journals).isEqualTo(succeeded);
        // 4. Every balance equals its ledger sum, every journal balances, the trial balance is zero
        assertLedgerIsConsistent();
    }

    @Test
    void concurrentRetriesWithSameIdempotencyKeyMoveMoneyExactlyOnce() throws Exception {
        Customer alice = newCustomer();
        AccountResponse aliceAcc = openSavings(alice);
        AccountResponse bobAcc = openSavings(newCustomer());
        deposit(alice, aliceAcc, "10000.00");

        String key = UUID.randomUUID().toString();
        TransferRequest request = new TransferRequest(aliceAcc.id(), bobAcc.accountNumber(), new BigDecimal("500.00"), "rent");

        int retries = 20;
        ExecutorService pool = Executors.newFixedThreadPool(retries);
        CountDownLatch startGate = new CountDownLatch(1);
        List<Future<TransactionResponse>> futures = new ArrayList<>();
        for (int i = 0; i < retries; i++) {
            futures.add(pool.submit(() -> {
                startGate.await();
                return transactionService.transfer(alice.id(), request, key).value();
            }));
        }
        startGate.countDown();
        Set<UUID> references = new java.util.HashSet<>();
        for (Future<TransactionResponse> future : futures) {
            references.add(future.get(60, TimeUnit.SECONDS).reference());
        }
        pool.shutdown();

        assertThat(references).as("every retry sees the same transaction").hasSize(1);
        assertThat(balanceOf(aliceAcc.id())).isEqualByComparingTo("9500.00");
        assertThat(balanceOf(bobAcc.id())).isEqualByComparingTo("500.00");
        assertLedgerIsConsistent();
    }

    private BigDecimal totalBalance(List<Party> parties) {
        return parties.stream().map(p -> balanceOf(p.account().id()))
                .reduce(BigDecimal.ZERO, BigDecimal::add).setScale(2, RoundingMode.UNNECESSARY);
    }
}
