package com.vaultbank.ledger;

import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BankTransactionRepository extends JpaRepository<BankTransaction, Long> {

    @EntityGraph(attributePaths = {"sourceAccount", "destinationAccount"})
    Optional<BankTransaction> findByReference(UUID reference);

    /** Locks the journal row so two admins cannot approve and reject the same transfer concurrently. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from BankTransaction t where t.reference = :reference")
    Optional<BankTransaction> findByReferenceForUpdate(@Param("reference") UUID reference);

    /** Amount of today's third-party transfers that count against the daily limit (pending ones included). */
    @Query("""
            select coalesce(sum(t.amount), 0) from BankTransaction t
            where t.initiatedById = :userId and t.type = :type and t.thirdParty = true
              and t.status <> :excludedStatus and t.createdAt >= :since""")
    BigDecimal sumThirdPartyTransfersSince(@Param("userId") Long userId, @Param("type") TransactionType type,
                                           @Param("excludedStatus") TransactionStatus excludedStatus,
                                           @Param("since") Instant since);

    @EntityGraph(attributePaths = {"sourceAccount", "destinationAccount"})
    Page<BankTransaction> findByStatus(TransactionStatus status, Pageable pageable);
}
