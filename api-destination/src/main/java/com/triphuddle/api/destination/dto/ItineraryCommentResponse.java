package com.triphuddle.api.destination.dto;

import java.time.Instant;
import java.util.UUID;

/**
 * A comment on an itinerary item. Deleted and hidden comments keep their place in the thread without a body.
 *
 * @param id the ID of the comment
 * @param itineraryId its itinerary
 * @param itemId its item, or null when the stop was removed from the day
 * @param dayNumber its day
 * @param placeId the place of its item, or null
 * @param authorId who wrote it, or null once their account is deleted
 * @param parentId the comment it replies to, or null
 * @param body the text, or null when deleted, or hidden from a traveller
 * @param isDeleted whether it was deleted
 * @param isHidden whether staff or reports hid it
 * @param hiddenReason why, for staff only
 * @param editedAt when it was last edited, or null
 * @param createdAt when it was written
 */
public record ItineraryCommentResponse(
        UUID id,
        UUID itineraryId,
        UUID itemId,
        int dayNumber,
        UUID placeId,
        UUID authorId,
        UUID parentId,
        String body,
        boolean isDeleted,
        boolean isHidden,
        String hiddenReason,
        Instant editedAt,
        Instant createdAt
) {
}
