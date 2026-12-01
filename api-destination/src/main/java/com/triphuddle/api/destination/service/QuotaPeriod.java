package com.triphuddle.api.destination.service;

import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;

/**
 * Monthly quotas count by UTC calendar month, kept as {@code yyyy-MM}.
 */
public final class QuotaPeriod {

    private QuotaPeriod() {
    }

    /**
     * Get the month a moment falls in.
     *
     * @param at the moment
     * @return the month, as yyyy-MM
     */
    public static String of(Instant at) {
        return YearMonth.from(at.atZone(ZoneOffset.UTC)).toString();
    }

    /**
     * Get when the month after a moment's starts, when its quotas reset.
     *
     * @param at the moment
     * @return the first instant of the next UTC month
     */
    public static Instant nextStart(Instant at) {
        return YearMonth.from(at.atZone(ZoneOffset.UTC)).plusMonths(1).atDay(1).atStartOfDay(ZoneOffset.UTC)
                .toInstant();
    }
}
