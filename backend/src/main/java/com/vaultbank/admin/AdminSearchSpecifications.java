package com.vaultbank.admin;

import com.vaultbank.account.Account;
import com.vaultbank.account.AccountStatus;
import com.vaultbank.account.AccountType;
import com.vaultbank.user.Role;
import com.vaultbank.user.User;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import java.util.Locale;
import org.springframework.data.jpa.domain.Specification;

/**
 * Admin search filters. Free text is matched with LIKE, so the user's own '%' and '_' are escaped:
 * searching for "a_b" must not mean "a, any character, b".
 */
final class AdminSearchSpecifications {

    private static final char ESCAPE = '\\';

    private AdminSearchSpecifications() {
    }

    static Specification<User> userMatches(String q) {
        String text = q.trim().toLowerCase(Locale.ROOT);
        String contains = "%" + escape(text) + "%";
        return (root, query, cb) -> cb.or(
                cb.like(cb.lower(root.get("fullName")), contains, ESCAPE),
                cb.like(root.get("email"), contains, ESCAPE),           // emails are stored lower-case
                cb.like(root.get("phone"), escape(text) + "%", ESCAPE),
                cb.equal(root.get("pan"), text.toUpperCase(Locale.ROOT)));
    }

    static Specification<User> hasRole(Role role) {
        return (root, query, cb) -> cb.equal(root.get("role"), role);
    }

    static Specification<User> isEnabled(boolean enabled) {
        return (root, query, cb) -> cb.equal(root.get("enabled"), enabled);
    }

    static Specification<Account> accountMatches(String q) {
        String text = q.trim().toLowerCase(Locale.ROOT);
        String contains = "%" + escape(text) + "%";
        return (root, query, cb) -> {
            Join<Account, User> owner = root.join("user", JoinType.LEFT);
            return cb.or(
                    cb.like(cb.lower(root.get("accountNumber")), escape(text) + "%", ESCAPE),
                    cb.like(owner.get("email"), contains, ESCAPE),
                    cb.like(cb.lower(owner.get("fullName")), contains, ESCAPE));
        };
    }

    static Specification<Account> hasStatus(AccountStatus status) {
        return (root, query, cb) -> cb.equal(root.get("status"), status);
    }

    static Specification<Account> hasType(AccountType type) {
        return (root, query, cb) -> cb.equal(root.get("type"), type);
    }

    static Specification<Account> customerAccounts() {
        return (root, query, cb) -> cb.notEqual(root.get("type"), AccountType.INTERNAL);
    }

    static <T> Specification<T> any() {
        return (root, query, cb) -> cb.conjunction();
    }

    static String escape(String text) {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
