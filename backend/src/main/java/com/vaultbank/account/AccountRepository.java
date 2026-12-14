package com.vaultbank.account;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AccountRepository extends JpaRepository<Account, Long>, JpaSpecificationExecutor<Account> {

    /** Admin search: the owner is fetched in the same query, so a page of 50 is 1 query, not 51. */
    @Override
    @EntityGraph(attributePaths = "user")
    Page<Account> findAll(Specification<Account> spec, Pageable pageable);

    List<Account> findByUserIdOrderByIdAsc(Long userId);

    /** SELECT ... FOR UPDATE: blocks other writers of this row until our transaction ends. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Account a where a.id = :id")
    Optional<Account> findByIdForUpdate(@Param("id") Long id);

    @Query("""
            select new com.vaultbank.account.AccountRef(a.id, u.id, a.type, a.accountNumber)
            from Account a left join a.user u where a.id = :id""")
    Optional<AccountRef> findRefById(@Param("id") Long id);

    @Query("""
            select new com.vaultbank.account.AccountRef(a.id, u.id, a.type, a.accountNumber)
            from Account a left join a.user u where a.accountNumber = :accountNumber""")
    Optional<AccountRef> findRefByAccountNumber(@Param("accountNumber") String accountNumber);

    @Query("select a.id from Account a where a.accountNumber = :accountNumber")
    Optional<Long> findIdByAccountNumber(@Param("accountNumber") String accountNumber);

    Page<Account> findByUserId(Long userId, Pageable pageable);

    Optional<Account> findByIdAndUserId(Long id, Long userId);

    long countByUserIdAndStatusNot(Long userId, AccountStatus status);

    @Query(value = "SELECT nextval('account_number_seq')", nativeQuery = true)
    long nextAccountNumberSequence();
}
