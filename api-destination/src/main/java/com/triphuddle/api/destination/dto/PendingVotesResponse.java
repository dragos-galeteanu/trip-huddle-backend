package com.triphuddle.api.destination.dto;

import java.util.List;
import java.util.UUID;

/**
 * What a traveller hasn't voted on yet in one upcoming trip: the items of its latest ready itinerary.
 *
 * @param planId the plan
 * @param planTitle its title
 * @param itineraryId its latest ready itinerary
 * @param itemIds the items without the traveller's vote, in itinerary order
 */
public record PendingVotesResponse(UUID planId, String planTitle, UUID itineraryId, List<UUID> itemIds) {
}
