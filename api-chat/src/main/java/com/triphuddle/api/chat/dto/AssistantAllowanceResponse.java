package com.triphuddle.api.chat.dto;

import java.time.Instant;

/**
 * How often a user may still ask Huddle AI today.
 *
 * @param limit the questions allowed a UTC day
 * @param used the questions asked today
 * @param resetsAt when the count starts again: the next midnight, UTC
 */
public record AssistantAllowanceResponse(
        int limit,
        int used,
        Instant resetsAt
) {
}
