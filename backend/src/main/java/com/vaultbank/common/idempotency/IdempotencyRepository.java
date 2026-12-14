package com.vaultbank.common.idempotency;

import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface IdempotencyRepository extends JpaRepository<IdempotencyRecord, Long> {

    /**
     * Claims the key. Returns 1 if this request claimed it, 0 if it already existed.
     * If another <i>uncommitted</i> transaction holds the same key, PostgreSQL blocks here until
     * that transaction commits (we get 0 and replay its response) or rolls back (we get 1 and proceed).
     * The unique index serialises duplicates without any application-level locking.
     */
    @Modifying
    @Query(value = """
            INSERT INTO idempotency_keys (user_id, idempotency_key, operation, request_hash, created_at)
            VALUES (:userId, :key, :operation, :requestHash, :createdAt)
            ON CONFLICT (user_id, idempotency_key) DO NOTHING
            """, nativeQuery = true)
    int tryClaim(@Param("userId") Long userId, @Param("key") String key, @Param("operation") String operation,
                 @Param("requestHash") String requestHash, @Param("createdAt") Instant createdAt);

    Optional<IdempotencyRecord> findByUserIdAndIdempotencyKey(Long userId, String idempotencyKey);

    @Modifying
    @Query("update IdempotencyRecord r set r.responseBody = :body where r.userId = :userId and r.idempotencyKey = :key")
    int storeResponse(@Param("userId") Long userId, @Param("key") String key, @Param("body") String body);

    @Modifying
    @Query("delete from IdempotencyRecord r where r.createdAt < :cutoff")
    int deleteCreatedBefore(@Param("cutoff") Instant cutoff);
}
