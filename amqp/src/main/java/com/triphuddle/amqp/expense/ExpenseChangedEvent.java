package com.triphuddle.amqp.expense;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Published after an expense or a settlement of a trip is recorded, changed or deleted, for its travellers to see.
 *
 * @param eventId the ID of this event, the same on every delivery
 * @param type what changed
 * @param planId the trip plan
 * @param groupId the plan's group, or null for a user's own plan
 * @param actorUserId who did it
 * @param travellerUserIds everyone who shares the plan now
 * @param targetId the expense or settlement
 * @param title the expense's title, or null for a settlement
 * @param amountMinor its amount, in the currency's minor units
 * @param currency its ISO 4217 code
 * @param changedAt when
 */
public record ExpenseChangedEvent(
        UUID eventId,
        ExpenseChangeType type,
        UUID planId,
        UUID groupId,
        UUID actorUserId,
        List<UUID> travellerUserIds,
        UUID targetId,
        String title,
        long amountMinor,
        String currency,
        Instant changedAt
) {
}
