package com.vaultbank.admin;

import com.vaultbank.admin.dto.AdminStatsResponse;
import com.vaultbank.admin.dto.AdminStatsResponse.Accounts;
import com.vaultbank.admin.dto.AdminStatsResponse.Customers;
import com.vaultbank.admin.dto.AdminStatsResponse.FixedDeposits;
import com.vaultbank.admin.dto.AdminStatsResponse.Loans;
import com.vaultbank.admin.dto.AdminStatsResponse.PendingReviews;
import com.vaultbank.admin.dto.AdminStatsResponse.Today;
import com.vaultbank.common.util.MoneyUtils;
import com.vaultbank.user.User;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Dashboard figures as plain SQL aggregates: reporting reads many rows and returns a few numbers,
 * which is the database's job, not Hibernate's (no entities are loaded).
 * <p>
 * REPEATABLE READ: in PostgreSQL every query in the transaction sees the same snapshot, so a
 * transfer committing halfway through cannot make "pending reviews" and "balances" disagree.
 */
@Service
@RequiredArgsConstructor
public class AdminStatsService {

    private final JdbcClient jdbc;
    private final Clock clock;

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public AdminStatsResponse stats() {
        LocalDate today = LocalDate.now(clock);
        Timestamp dayStart = Timestamp.from(today.atStartOfDay(clock.getZone()).toInstant());

        Customers customers = jdbc.sql("""
                        SELECT count(*), count(*) FILTER (WHERE NOT enabled),
                               count(*) FILTER (WHERE date_of_birth <= :seniorCutoff),
                               count(*) FILTER (WHERE created_at >= :dayStart)
                        FROM users WHERE role = 'CUSTOMER'""")
                .param("seniorCutoff", today.minusYears(User.SENIOR_CITIZEN_AGE))
                .param("dayStart", dayStart)
                .query((rs, n) -> new Customers(rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getLong(4)))
                .single();

        Accounts accounts = jdbc.sql("""
                        SELECT count(*), count(*) FILTER (WHERE status = 'ACTIVE'),
                               count(*) FILTER (WHERE status = 'FROZEN'), count(*) FILTER (WHERE status = 'CLOSED'),
                               COALESCE(SUM(balance), 0)
                        FROM accounts WHERE account_type <> 'INTERNAL'""")
                .query((rs, n) -> new Accounts(rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getLong(4),
                        money(rs.getBigDecimal(5))))
                .single();

        Today activity = jdbc.sql("""
                        SELECT count(*),
                               COALESCE(SUM(amount) FILTER (WHERE transaction_type = 'DEPOSIT'), 0),
                               COALESCE(SUM(amount) FILTER (WHERE transaction_type = 'WITHDRAWAL'), 0),
                               COALESCE(SUM(amount) FILTER (WHERE transaction_type = 'TRANSFER' AND status <> 'REJECTED'), 0)
                        FROM transactions WHERE created_at >= :dayStart""")
                .param("dayStart", dayStart)
                .query((rs, n) -> new Today(rs.getLong(1), money(rs.getBigDecimal(2)), money(rs.getBigDecimal(3)),
                        money(rs.getBigDecimal(4))))
                .single();

        PendingReviews reviews = jdbc.sql("""
                        SELECT (SELECT count(*) FROM transactions WHERE status = 'PENDING_REVIEW'),
                               (SELECT COALESCE(SUM(amount), 0) FROM transactions WHERE status = 'PENDING_REVIEW'),
                               (SELECT count(*) FROM loans WHERE status = 'UNDER_REVIEW')""")
                .query((rs, n) -> new PendingReviews(rs.getLong(1), money(rs.getBigDecimal(2)), rs.getLong(3)))
                .single();

        Map<String, BigDecimal> system = new LinkedHashMap<>();
        jdbc.sql("SELECT account_number, balance FROM accounts WHERE account_type = 'INTERNAL'")
                .query(rs -> {
                    system.put(rs.getString(1), rs.getBigDecimal(2));
                });

        FixedDeposits fds = jdbc.sql("""
                        SELECT count(*), COALESCE(SUM(principal), 0) FROM fixed_deposits WHERE status = 'ACTIVE'""")
                .query((rs, n) -> new FixedDeposits(rs.getLong(1), money(rs.getBigDecimal(2)),
                        // an expense account's balance is negative: show the amount paid out as positive
                        money(system.getOrDefault("INT-FD-INTEREST", BigDecimal.ZERO).negate())))
                .single();

        Map<String, Long> loansByStatus = new LinkedHashMap<>();
        jdbc.sql("SELECT status, count(*) FROM loans GROUP BY status ORDER BY status")
                .query(rs -> {
                    loansByStatus.put(rs.getString(1), rs.getLong(2));
                });
        BigDecimal outstanding = jdbc.sql("""
                        SELECT COALESCE(SUM(outstanding_principal), 0) FROM loans WHERE status IN ('DISBURSED', 'OVERDUE')""")
                .query(BigDecimal.class).single();
        Loans loans = new Loans(loansByStatus, money(outstanding),
                money(system.getOrDefault("INT-LOAN-INTEREST", BigDecimal.ZERO)),
                money(system.getOrDefault("INT-LOAN-FEES", BigDecimal.ZERO)));

        return new AdminStatsResponse(Instant.now(clock), today, customers, accounts, activity, reviews, fds, loans);
    }

    private static BigDecimal money(BigDecimal value) {
        return MoneyUtils.normalize(value == null ? BigDecimal.ZERO : value);
    }
}
