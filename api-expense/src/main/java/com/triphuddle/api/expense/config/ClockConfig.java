package com.triphuddle.api.expense.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/**
 * The clock the service reads the time from, which tests can replace.
 */
@Configuration
public class ClockConfig {

    /**
     * Registers the system clock, in UTC.
     *
     * @return the clock
     */
    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}
