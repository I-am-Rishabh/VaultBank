package com.vaultbank.credit;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CreditReportRepository extends JpaRepository<CreditReport, Long> {

    /**
     * A constructor projection, not the entity: it always reads the row from the database, so it
     * sees the atomic UPDATE below even if a CreditReport entity is already in the persistence context.
     */
    @Query("""
            select new com.vaultbank.credit.CreditScore(r.pan, r.score, r.missedPayments, r.bureau, r.updatedAt)
            from CreditReport r where r.pan = :pan""")
    Optional<CreditScore> findScoreByPan(@Param("pan") String pan);

    /** First enquiry wins: two concurrent enquiries for a new PAN insert one row, never fail. */
    @Modifying
    @Query(value = """
            INSERT INTO credit_reports (pan, score, bureau) VALUES (:pan, :score, :bureau)
            ON CONFLICT (pan) DO NOTHING""", nativeQuery = true)
    int insertIfAbsent(@Param("pan") String pan, @Param("score") int score, @Param("bureau") String bureau);

    /** Atomic read-modify-write in SQL: no lost update if two missed EMIs are reported at once. */
    @Modifying(flushAutomatically = true)
    @Query(value = """
            UPDATE credit_reports
            SET score = GREATEST(300, score - :penalty), missed_payments = missed_payments + 1,
                version = version + 1, updated_at = now()
            WHERE pan = :pan""", nativeQuery = true)
    int applyMissedPayment(@Param("pan") String pan, @Param("penalty") int penalty);
}
