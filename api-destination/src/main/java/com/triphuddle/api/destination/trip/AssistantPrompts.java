package com.triphuddle.api.destination.trip;

import com.triphuddle.amqp.chat.AssistantRequestedEvent;
import com.triphuddle.api.destination.content.PlacePrompts;
import com.triphuddle.api.destination.entity.Itinerary;
import com.triphuddle.api.destination.entity.ItineraryDay;
import com.triphuddle.api.destination.entity.ItineraryItem;
import com.triphuddle.api.destination.entity.Place;
import com.triphuddle.api.destination.entity.TripPlan;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The prompts for Huddle AI in a group's chat: the trip as it stands, the places it may use, the chat so far, and
 * the question.
 */
final class AssistantPrompts {

    private AssistantPrompts() {
    }

    static String system(String languageCode) {
        return """
                You are Huddle AI, a friendly travel assistant inside a group's chat in a trip-planning app.
                Answer in %s, in at most 1,200 characters, speaking to the whole group.
                When the question asks to change the trip and there is an itinerary, add a proposal: REPLACE_DAY with
                every item of the new day, ADD_ITEMS with the items to add to a day, REMOVE_ITEMS with the IDs of
                items to remove, or SUGGEST_PLACES with offered placeIds to consider. Use only itinerary, item and
                place IDs given below, and "" or 0 for fields a proposal doesn't use. Otherwise the proposal is null.
                Opening days and hours vary: do not state them as fact. Do not invent prices.
                Answer only with JSON matching the schema.
                """.formatted(PlacePrompts.languageName(languageCode));
    }

    static String request(TripPlan plan, List<Place> destinations, Collection<Place> candidates,
                          Itinerary itinerary, Map<UUID, String> placeNames, AssistantRequestedEvent event) {
        StringBuilder text = new StringBuilder();
        if (plan == null) {
            text.append("The group has no upcoming trip plan, so there is nothing to change: the proposal is null.\n");
        } else {
            text.append(ItineraryPrompts.trip(plan, destinations)).append(ItineraryPrompts.offered(candidates));
            text.append(itinerary == null ? "\nThe trip has no itinerary yet: only SUGGEST_PLACES is possible.\n"
                    : itineraryText(itinerary, placeNames));
        }
        if (!event.recentMessages().isEmpty()) {
            text.append("\nThe chat so far, oldest first (traveller | message):\n");
            event.recentMessages().forEach(message -> text.append(shortId(message.authorId())).append(" | ")
                    .append(message.body().replace('\n', ' ')).append('\n'));
        }
        text.append("\nThe question, from ").append(shortId(event.requesterId())).append(":\n")
                .append(event.prompt()).append('\n');
        return text.toString();
    }

    private static String itineraryText(Itinerary itinerary, Map<UUID, String> placeNames) {
        StringBuilder text = new StringBuilder("\nThe itinerary, itineraryId ").append(itinerary.getId())
                .append(" (itemId | time of day | title | place):\n");
        for (ItineraryDay day : itinerary.getDays()) {
            text.append("Day ").append(day.getDayNumber()).append(", ").append(day.getDate()).append(": ")
                    .append(day.getTitle()).append('\n');
            for (ItineraryItem item : day.getItems()) {
                text.append("  ").append(item.getId()).append(" | ").append(item.getTimeOfDay()).append(" | ")
                        .append(item.getTitle()).append(" | ").append(item.getPlaceId() == null ? "-"
                                : placeNames.getOrDefault(item.getPlaceId(), "-") + " (" + item.getPlaceId() + ")")
                        .append('\n');
            }
        }
        return text.toString();
    }

    // Travellers by a short handle, not their name, which this service doesn't have.
    private static String shortId(UUID userId) {
        return userId == null ? "someone" : "traveller-" + userId.toString().substring(0, 8);
    }
}
