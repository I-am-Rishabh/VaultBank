package com.vaultbank.fd;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface FdRateSlabRepository extends JpaRepository<FdRateSlab, Long> {

    /** At most one row matches: the DB exclusion constraint forbids overlapping slabs. */
    @Query("select s from FdRateSlab s where :months between s.minTenureMonths and s.maxTenureMonths")
    Optional<FdRateSlab> findSlabFor(@Param("months") int months);

    List<FdRateSlab> findAllByOrderByMinTenureMonthsAsc();
}
