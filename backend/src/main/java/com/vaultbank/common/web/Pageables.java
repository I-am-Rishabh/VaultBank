package com.vaultbank.common.web;

import com.vaultbank.common.exception.BadRequestException;
import java.util.Set;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/**
 * Sort-field allow-listing. Passing a client's ?sort=... straight to JPA would turn a typo into
 * a 500 and allow sorting on fields that were never meant to be exposed.
 * Always appends "id" as a tie-breaker, so rows with equal timestamps keep a stable order across pages.
 */
public final class Pageables {

    private Pageables() {
    }

    public static Pageable sanitize(Pageable requested, Set<String> sortable, Sort defaultSort) {
        for (Sort.Order order : requested.getSort()) {
            if (!sortable.contains(order.getProperty())) {
                throw new BadRequestException("Cannot sort by '%s'; allowed: %s".formatted(order.getProperty(), sortable));
            }
        }
        Sort sort = requested.getSort().isSorted() ? requested.getSort() : defaultSort;
        Sort.Direction tieBreakDirection = sort.stream().findFirst().map(Sort.Order::getDirection).orElse(Sort.Direction.DESC);
        return PageRequest.of(requested.getPageNumber(), requested.getPageSize(), sort.and(Sort.by(tieBreakDirection, "id")));
    }
}
