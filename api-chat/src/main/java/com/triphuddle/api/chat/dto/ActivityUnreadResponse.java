package com.triphuddle.api.chat.dto;

import java.time.Instant;

/**
 * What the bell shows: how many feed entries are new to the user.
 *
 * @param count the entries after {@code seenUpTo} that others did, at most 99
 * @param hasMore true when there are more than 99, for a "99+"
 * @param seenUpTo how far the user has seen the feed, or null if never
 */
public record ActivityUnreadResponse(
        int count,
        boolean hasMore,
        Instant seenUpTo
) {
}
