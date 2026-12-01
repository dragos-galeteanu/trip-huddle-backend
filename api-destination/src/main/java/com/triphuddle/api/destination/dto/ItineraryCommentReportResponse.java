package com.triphuddle.api.destination.dto;

import com.triphuddle.api.destination.entity.ReviewReportStatus;

import java.time.Instant;
import java.util.UUID;

/**
 * A report of an itinerary comment, as staff see it.
 *
 * @param id the ID of the report
 * @param comment the comment, with its body
 * @param reporterId who reported it
 * @param reason why
 * @param status OPEN, KEPT or HIDDEN
 * @param createdAt when it was reported
 * @param resolvedByUserId who settled it, or null
 * @param resolvedAt when, or null
 */
public record ItineraryCommentReportResponse(UUID id, ItineraryCommentResponse comment, UUID reporterId, String reason,
                                             ReviewReportStatus status, Instant createdAt, UUID resolvedByUserId,
                                             Instant resolvedAt) {
}
