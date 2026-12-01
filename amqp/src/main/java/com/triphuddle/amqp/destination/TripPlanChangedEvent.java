package com.triphuddle.amqp.destination;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Published when a trip plan is created or changed, with the whole plan as consumers copy it.
 *
 * @param planId the ID of the plan
 * @param ownerType USER or GROUP
 * @param ownerId the ID of the user or group that owns it
 * @param groupId the owning group, or null for a user's own plan
 * @param title the plan's title
 * @param startDate the trip's first day
 * @param endDate the trip's last day
 * @param travellerUserIds everyone who shares the plan at the time of the change: its user, or its group's members
 * @param isCreated whether the plan was just created
 * @param changedAt when it changed; a consumer keeps the copy with the latest
 */
public record TripPlanChangedEvent(
        UUID planId,
        String ownerType,
        UUID ownerId,
        UUID groupId,
        String title,
        LocalDate startDate,
        LocalDate endDate,
        List<UUID> travellerUserIds,
        boolean isCreated,
        Instant changedAt
) {
}
