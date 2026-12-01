package com.triphuddle.api.destination.dto;

import java.time.Instant;

/**
 * A subscriber's AI itineraries this month.
 *
 * @param limit how many their licenses give a month; null for unlimited, 0 for none
 * @param used how many were taken this month, including any being written now
 * @param resetsAt when the count starts again: the first instant of next month, UTC
 */
public record ItineraryQuotaResponse(
        Integer limit,
        int used,
        Instant resetsAt
) {
}
