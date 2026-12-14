package com.vaultbank.fd;

import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface FixedDepositRepository extends JpaRepository<FixedDeposit, Long> {

    @EntityGraph(attributePaths = {"linkedAccount", "renewedFrom"})
    Page<FixedDeposit> findByUserId(Long userId, Pageable pageable);

    @EntityGraph(attributePaths = {"linkedAccount", "renewedFrom"})
    Page<FixedDeposit> findByUserIdAndStatus(Long userId, FdStatus status, Pageable pageable);

    @EntityGraph(attributePaths = {"linkedAccount", "renewedFrom"})
    Optional<FixedDeposit> findByIdAndUserId(Long id, Long userId);

    /** Customer action: wait for the lock (it is held for milliseconds at most). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select f from FixedDeposit f where f.id = :id")
    Optional<FixedDeposit> findByIdForUpdate(@Param("id") Long id);

    /**
     * Batch job: SKIP LOCKED returns nothing if another worker (or a customer's premature
     * withdrawal) holds the row. Several app instances can then run the job at once, each
     * taking different FDs, with no external scheduler lock.
     */
    @Query(value = "SELECT * FROM fixed_deposits WHERE id = :id FOR UPDATE SKIP LOCKED", nativeQuery = true)
    Optional<FixedDeposit> findByIdForUpdateSkipLocked(@Param("id") Long id);

    /** Keyset pagination (id > last seen): stable even while the job changes rows it already passed. */
    @Query("""
            select f.id from FixedDeposit f
            where f.status = com.vaultbank.fd.FdStatus.ACTIVE and f.maturityDate <= :businessDate and f.id > :afterId
            order by f.id""")
    List<Long> findDueIds(@Param("businessDate") LocalDate businessDate, @Param("afterId") long afterId, Limit limit);

    long countByUserIdAndStatus(Long userId, FdStatus status);

    @Query(value = "SELECT nextval('fd_number_seq')", nativeQuery = true)
    long nextFdNumberSequence();
}
