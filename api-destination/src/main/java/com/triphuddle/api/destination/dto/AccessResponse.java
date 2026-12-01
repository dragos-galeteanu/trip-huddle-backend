package com.triphuddle.api.destination.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;
import java.util.UUID;

/**
 * What a user, or one of their groups, may do with the service.
 *
 * @param groupId the group; absent for the user's own access
 * @param hasAccess true if a current license gives access, the grace included
 * @param graceUntil set while access holds only through the grace after a period ended; null otherwise
 * @param itineraryQuota the AI itineraries for plans of this user or group
 */
public record AccessResponse(
        @JsonInclude(JsonInclude.Include.NON_NULL) UUID groupId,
        boolean hasAccess,
        Instant graceUntil,
        ItineraryQuotaResponse itineraryQuota
) {
}
