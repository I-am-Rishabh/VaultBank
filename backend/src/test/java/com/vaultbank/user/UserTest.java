package com.vaultbank.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.vaultbank.common.exception.BusinessRuleException;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class UserTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 6, 15);

    private static User bornOn(LocalDate dob) {
        return User.newCustomer("Test", "t@example.com", "9876543210", "ABCDE1234F", dob, BigDecimal.TEN, "hash");
    }

    @Test
    void becomesSeniorCitizenOnSixtiethBirthday() {
        assertThat(bornOn(LocalDate.of(1966, 6, 15)).isSeniorCitizen(TODAY)).isTrue();
    }

    @Test
    void isNotSeniorCitizenOneDayBeforeSixtiethBirthday() {
        User user = bornOn(LocalDate.of(1966, 6, 16));
        assertThat(user.ageOn(TODAY)).isEqualTo(59);
        assertThat(user.isSeniorCitizen(TODAY)).isFalse();
    }

    @Test
    void leapDayBirthdayIsHandled() {
        // Born 29 Feb 1964: on 28 Feb 2024 still 59, on 29 Feb 2024 turns 60
        User user = bornOn(LocalDate.of(1964, 2, 29));
        assertThat(user.isSeniorCitizen(LocalDate.of(2024, 2, 28))).isFalse();
        assertThat(user.isSeniorCitizen(LocalDate.of(2024, 2, 29))).isTrue();
    }

    @Test
    void selfRegistrationCreatesEnabledCustomer() {
        User user = bornOn(LocalDate.of(1990, 1, 1));
        assertThat(user.getRole()).isEqualTo(Role.CUSTOMER);
        assertThat(user.isEnabled()).isTrue();
        assertThat(user.isAdmin()).isFalse();
    }

    @Test
    void panMaskingShowsOnlyLastFour() {
        assertThat(UserMapper.maskPan("ABCDE1234F")).isEqualTo("******234F");
        assertThat(UserMapper.maskPan(null)).isEqualTo("****");
    }

    @Test
    void disableAndEnableAreGuarded() {
        User user = bornOn(LocalDate.of(1990, 1, 1));
        assertThat(user.isEnabled()).isTrue();
        user.disable();
        assertThat(user.isEnabled()).isFalse();
        assertThatThrownBy(user::disable).isInstanceOf(BusinessRuleException.class).hasMessageContaining("already disabled");
        user.enable();
        assertThat(user.isEnabled()).isTrue();
        assertThatThrownBy(user::enable).isInstanceOf(BusinessRuleException.class).hasMessageContaining("already enabled");
    }

    @Test
    void administratorsCannotBeDisabled() {
        User admin = bornOn(LocalDate.of(1990, 1, 1));
        org.springframework.test.util.ReflectionTestUtils.setField(admin, "role", Role.ADMIN);
        assertThatThrownBy(admin::disable).isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("Administrator accounts cannot be disabled");
    }
}
