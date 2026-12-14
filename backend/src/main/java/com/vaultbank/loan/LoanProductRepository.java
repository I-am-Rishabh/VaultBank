package com.vaultbank.loan;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LoanProductRepository extends JpaRepository<LoanProduct, Long> {

    Optional<LoanProduct> findByLoanType(LoanType loanType);

    List<LoanProduct> findAllByOrderByIdAsc();
}
