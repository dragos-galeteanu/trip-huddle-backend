package com.triphuddle.api.destination.entity;

import java.util.List;
import java.util.UUID;

/**
 * What a proposal would change: the items to put on the day, the items to take off it, or the places to consider.
 *
 * @param items the items, in order, for REPLACE_DAY and ADD_ITEMS
 * @param removeItemIds the items to remove, for REMOVE_ITEMS
 * @param placeIds the places, for SUGGEST_PLACES
 */
public record ProposalPayload(List<Item> items, List<UUID> removeItemIds, List<UUID> placeIds) {

    /**
     * An item as proposed.
     *
     * @param timeOfDay MORNING, AFTERNOON or EVENING
     * @param title its title
     * @param description what it is, or null
     * @param placeId a known, listed place, or null
     * @param durationMinutes roughly how long, or null
     * @param tips tips, or null
     */
    public record Item(TimeOfDay timeOfDay, String title, String description, UUID placeId, Integer durationMinutes,
                       String tips) {
    }
}
