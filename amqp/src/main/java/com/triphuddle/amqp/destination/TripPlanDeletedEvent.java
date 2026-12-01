package com.triphuddle.amqp.destination;

import java.time.Instant;
import java.util.UUID;

/**
 * Published when a trip plan is deleted; a deleted plan never comes back.
 *
 * @param planId the ID of the plan
 * @param groupId the owning group, or null for a user's own plan
 * @param changedAt when it was deleted
 */
public record TripPlanDeletedEvent(
        UUID planId,
        UUID groupId,
        Instant changedAt
) {
}
