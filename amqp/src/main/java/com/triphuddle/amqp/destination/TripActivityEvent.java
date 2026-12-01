package com.triphuddle.amqp.destination;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Published after something changed in a trip, for its travellers to see it live.
 *
 * @param eventId the ID of this event, the same on every delivery
 * @param planId the trip plan
 * @param itineraryId the itinerary it concerns, or null
 * @param groupId the owning group, or null for a user's own plan
 * @param actorUserId who did it, or null when nobody did (an AI answer, a timeout)
 * @param travellerUserIds everyone who shares the plan: its user, or its group's members
 * @param type what happened
 * @param targetId what it happened to, such as an item, or null
 * @param params details for the client to show, by name; see {@link TripActivityType}
 * @param occurredAt when it happened
 */
public record TripActivityEvent(
        UUID eventId,
        UUID planId,
        UUID itineraryId,
        UUID groupId,
        UUID actorUserId,
        List<UUID> travellerUserIds,
        TripActivityType type,
        UUID targetId,
        Map<String, String> params,
        Instant occurredAt
) {
}
