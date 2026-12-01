package com.triphuddle.api.destination.trip;

import com.triphuddle.api.destination.entity.Itinerary;
import com.triphuddle.api.destination.entity.ItineraryItem;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * When items of a day are removed or replaced, carries what travellers said about a place, their votes and
 * comments, over to the new item for the same place on the same day.
 */
@Component
@RequiredArgsConstructor
public class ItineraryItemSuccession {

    private final VoteService voteService;
    private final ItineraryCommentService commentService;

    /**
     * An item as it was before it was removed.
     *
     * @param id its ID
     * @param placeId its place, or null
     */
    public record Removed(UUID id, UUID placeId) {

        /**
         * Remember an item about to be removed.
         *
         * @param item the item
         * @return what is kept of it
         */
        public static Removed of(ItineraryItem item) {
            return new Removed(item.getId(), item.getPlaceId());
        }
    }

    /**
     * Carry votes and comments over from removed items to the added items with the same place; the new items must
     * already have their IDs.
     *
     * @param itinerary the itinerary
     * @param dayNumber the day
     * @param removed the items removed from the day
     * @param added the items added to it
     */
    public void apply(Itinerary itinerary, int dayNumber, List<Removed> removed, List<ItineraryItem> added) {
        // Each new item takes over from at most one removed item, the first with the same place.
        Map<UUID, List<UUID>> addedByPlace = new HashMap<>();
        added.stream().filter(item -> item.getPlaceId() != null)
                .forEach(item -> addedByPlace.computeIfAbsent(item.getPlaceId(), key -> new ArrayList<>())
                        .add(item.getId()));
        Map<UUID, UUID> successors = new LinkedHashMap<>();
        for (Removed item : removed) {
            List<UUID> candidates = item.placeId() == null ? null : addedByPlace.get(item.placeId());
            if (candidates != null && !candidates.isEmpty()) {
                successors.put(item.id(), candidates.remove(0));
            }
        }
        List<UUID> removedIds = removed.stream().map(Removed::id).toList();
        voteService.onItemsReplaced(itinerary.getPlan().getId(), removedIds, successors);
        commentService.onItemsReplaced(itinerary, dayNumber, removedIds, successors, added);
    }
}
