package com.vaultbank.ledger;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface LedgerEntryRepository extends JpaRepository<LedgerEntry, Long>, JpaSpecificationExecutor<LedgerEntry> {

    /**
     * The entity graph fetches each entry's transaction and accounts in the same query.
     * Without it, a 20-row statement page would cost 1 + 20 x 3 queries (the N+1 problem).
     * Spring Data applies it to the SELECT only, not the COUNT query.
     */
    @Override
    @EntityGraph(attributePaths = {"account", "transaction", "transaction.sourceAccount", "transaction.destinationAccount"})
    Page<LedgerEntry> findAll(Specification<LedgerEntry> spec, Pageable pageable);
}
