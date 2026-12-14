package com.vaultbank.common.config;

import java.time.Clock;
import java.time.ZoneId;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * A single injectable {@link Clock} instead of calling {@code LocalDate.now()} everywhere.
 * Date logic (FD maturity, EMI due dates, daily limits, senior-citizen age) can then be
 * unit-tested with {@code Clock.fixed(...)} and no waiting or mocking of statics.
 * Business dates use the bank's zone (IST); stored timestamps are UTC instants.
 */
@Configuration
public class TimeConfig {

    @Bean
    Clock clock(@Value("${app.time-zone:Asia/Kolkata}") String zone) {
        return Clock.system(ZoneId.of(zone));
    }
}
