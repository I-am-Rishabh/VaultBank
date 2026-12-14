package com.vaultbank.common.config;

import com.vaultbank.common.exception.BadRequestException;
import java.time.Clock;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Resolves the business date for an admin-triggered job run: today by default, the future only in demo mode. */
@Component
@RequiredArgsConstructor
public class BusinessDates {

    private final DemoProperties demo;
    private final Clock clock;

    public LocalDate today() {
        return LocalDate.now(clock);
    }

    public LocalDate resolveJobDate(LocalDate asOf) {
        LocalDate today = today();
        LocalDate businessDate = asOf == null ? today : asOf;
        if (businessDate.isAfter(today) && !demo.timeTravelEnabled()) {
            throw new BadRequestException(
                    "Running a job for a future date is disabled (set DEMO_TIME_TRAVEL_ENABLED=true for demos)");
        }
        return businessDate;
    }
}
