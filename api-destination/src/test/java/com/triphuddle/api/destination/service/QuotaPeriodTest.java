package com.triphuddle.api.destination.service;

import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class QuotaPeriodTest {

    @Test
    void aMonthIsTheUtcCalendarMonthAndItsQuotasResetAtTheNextOnesFirstInstant() {
        Instant lastMoment = Instant.parse("2026-12-31T23:59:59.999Z");

        assertThat(QuotaPeriod.of(lastMoment)).isEqualTo("2026-12");
        assertThat(QuotaPeriod.nextStart(lastMoment)).isEqualTo(Instant.parse("2027-01-01T00:00:00Z"));
        assertThat(QuotaPeriod.of(Instant.parse("2027-01-01T00:00:00Z"))).isEqualTo("2027-01");
        assertThat(QuotaPeriod.nextStart(Instant.parse("2027-02-10T12:00:00Z")))
                .isEqualTo(Instant.parse("2027-03-01T00:00:00Z"));
    }
}
