package com.vaultbank.user;

import com.vaultbank.common.entity.AuditableEntity;
import com.vaultbank.common.exception.BusinessRuleException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Period;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * A bank customer or administrator.
 * <p>
 * No Lombok {@code @Data} or {@code @EqualsAndHashCode} on entities: generated equals/hashCode
 * over mutable fields and lazy associations breaks Set semantics and can trigger lazy loading.
 * There are no public setters; state changes go through intention-revealing methods.
 * <p>
 * The senior-citizen flag is <b>derived</b> from date of birth, never stored: a stored flag
 * would go stale the day the customer turns 60.
 */
@Getter
@Entity
@Table(name = "users")
@NoArgsConstructor(access = AccessLevel.PROTECTED) // for JPA only
public class User extends AuditableEntity {

    public static final int SENIOR_CITIZEN_AGE = 60;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "full_name", nullable = false, length = 100)
    private String fullName;

    @Column(nullable = false, length = 255)
    private String email;

    @Column(nullable = false, length = 10)
    private String phone;

    @Column(nullable = false, length = 10)
    private String pan;

    @Column(name = "date_of_birth", nullable = false)
    private LocalDate dateOfBirth;

    @Column(name = "monthly_income", nullable = false, precision = 19, scale = 2)
    private BigDecimal monthlyIncome;

    @Column(name = "password_hash", nullable = false, length = 100)
    private String passwordHash;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Role role;

    @Column(nullable = false)
    private boolean enabled;

    @Version
    private long version;

    private User(String fullName, String email, String phone, String pan, LocalDate dateOfBirth,
                 BigDecimal monthlyIncome, String passwordHash, Role role) {
        this.fullName = fullName;
        this.email = email;
        this.phone = phone;
        this.pan = pan;
        this.dateOfBirth = dateOfBirth;
        this.monthlyIncome = monthlyIncome;
        this.passwordHash = passwordHash;
        this.role = role;
        this.enabled = true;
    }

    /** Self-registration always creates a CUSTOMER; admins are seeded or promoted by an admin. */
    public static User newCustomer(String fullName, String email, String phone, String pan,
                                   LocalDate dateOfBirth, BigDecimal monthlyIncome, String passwordHash) {
        return new User(fullName, email, phone, pan, dateOfBirth, monthlyIncome, passwordHash, Role.CUSTOMER);
    }

    public int ageOn(LocalDate date) {
        return Period.between(dateOfBirth, date).getYears();
    }

    public boolean isSeniorCitizen(LocalDate today) {
        return ageOn(today) >= SENIOR_CITIZEN_AGE;
    }

    public boolean isAdmin() {
        return role == Role.ADMIN;
    }

    /** Blocks login and token refresh. Admins cannot be disabled through the API (no self-lockout). */
    public void disable() {
        if (isAdmin()) {
            throw new BusinessRuleException("Administrator accounts cannot be disabled");
        }
        if (!enabled) {
            throw new BusinessRuleException("User is already disabled");
        }
        this.enabled = false;
    }

    public void enable() {
        if (enabled) {
            throw new BusinessRuleException("User is already enabled");
        }
        this.enabled = true;
    }
}
