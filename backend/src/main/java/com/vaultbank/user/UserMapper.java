package com.vaultbank.user;

import com.vaultbank.user.dto.UserResponse;
import java.time.Clock;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Hand-written rather than MapStruct: half of this mapping is derived (age, senior flag
 * from the Clock, PAN masking), which MapStruct expressions would only obscure.
 * MapStruct is kept for the purely mechanical DTO mappings in later modules.
 */
@Component
@RequiredArgsConstructor
public class UserMapper {

    private final Clock clock;

    public UserResponse toResponse(User user) {
        LocalDate today = LocalDate.now(clock);
        return new UserResponse(
                user.getId(),
                user.getFullName(),
                user.getEmail(),
                user.getPhone(),
                maskPan(user.getPan()),
                user.getDateOfBirth(),
                user.ageOn(today),
                user.isSeniorCitizen(today),
                user.getMonthlyIncome(),
                user.getRole(),
                user.getCreatedAt());
    }

    /** ABCDE1234F -> ******234F. Enough for the customer to recognise it, useless to anyone else. */
    public static String maskPan(String pan) {
        if (pan == null || pan.length() < 4) {
            return "****";
        }
        return "*".repeat(pan.length() - 4) + pan.substring(pan.length() - 4);
    }
}
