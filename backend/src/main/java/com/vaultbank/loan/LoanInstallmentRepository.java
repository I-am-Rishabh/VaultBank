package com.vaultbank.loan;

import java.time.LocalDate;
import java.util.List;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface LoanInstallmentRepository extends JpaRepository<LoanInstallment, Long> {

    List<LoanInstallment> findByLoanIdOrderByInstallmentNumber(Long loanId);

    /** Unpaid installments due on or before the business date, oldest first (they are paid in order). */
    @Query("""
            select i from LoanInstallment i
            where i.loan.id = :loanId and i.status <> com.vaultbank.loan.InstallmentStatus.PAID and i.dueDate <= :businessDate
            order by i.installmentNumber""")
    List<LoanInstallment> findUnpaidDue(@Param("loanId") Long loanId, @Param("businessDate") LocalDate businessDate);

    /** EMI job keyset query: running loans with something due, by id after the cursor. */
    @Query("""
            select distinct i.loan.id from LoanInstallment i
            where i.status <> com.vaultbank.loan.InstallmentStatus.PAID and i.dueDate <= :businessDate
              and i.loan.id > :afterId
              and i.loan.status in (com.vaultbank.loan.LoanStatus.DISBURSED, com.vaultbank.loan.LoanStatus.OVERDUE)
            order by i.loan.id""")
    List<Long> findLoanIdsWithDueInstallments(@Param("businessDate") LocalDate businessDate,
                                              @Param("afterId") long afterId, Limit limit);
}
