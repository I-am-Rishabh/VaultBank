package com.vaultbank.loan;

import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface LoanRepository extends JpaRepository<Loan, Long> {

    @EntityGraph(attributePaths = "disbursementAccount")
    Page<Loan> findByUserId(Long userId, Pageable pageable);

    @EntityGraph(attributePaths = "disbursementAccount")
    Page<Loan> findByUserIdAndStatus(Long userId, LoanStatus status, Pageable pageable);

    @EntityGraph(attributePaths = "disbursementAccount")
    Optional<Loan> findByIdAndUserId(Long id, Long userId);

    @EntityGraph(attributePaths = {"disbursementAccount", "user"})
    Page<Loan> findByStatus(LoanStatus status, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select l from Loan l where l.id = :id")
    Optional<Loan> findByIdForUpdate(@Param("id") Long id);

    /** EMI job: skip a loan someone else is working on (another instance, or the customer accepting it). */
    @Query(value = "SELECT * FROM loans WHERE id = :id FOR UPDATE SKIP LOCKED", nativeQuery = true)
    Optional<Loan> findByIdForUpdateSkipLocked(@Param("id") Long id);

    /** Monthly obligations already committed to us, for the FOIR check. */
    @Query("select coalesce(sum(l.emi), 0) from Loan l where l.user.id = :userId and l.status in :statuses")
    BigDecimal sumEmiByUserIdAndStatusIn(@Param("userId") Long userId, @Param("statuses") Collection<LoanStatus> statuses);

    long countByUserIdAndStatusIn(Long userId, Collection<LoanStatus> statuses);

    @Query(value = "SELECT nextval('loan_number_seq')", nativeQuery = true)
    long nextLoanNumberSequence();
}
