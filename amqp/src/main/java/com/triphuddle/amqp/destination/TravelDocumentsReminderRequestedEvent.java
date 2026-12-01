package com.triphuddle.amqp.destination;

import java.time.LocalDate;
import java.util.UUID;

/**
 * Published when a group admin reminds a fellow traveller to enter their nationalities and residence permits.
 *
 * @param planId the trip plan
 * @param planTitle its title
 * @param userId the traveller to remind
 * @param requestedByUserId the group admin who asked
 * @param startDate the trip's first day
 * @param planUrl the plan's page in the frontend
 */
public record TravelDocumentsReminderRequestedEvent(
        UUID planId,
        String planTitle,
        UUID userId,
        UUID requestedByUserId,
        LocalDate startDate,
        String planUrl
) {
}
