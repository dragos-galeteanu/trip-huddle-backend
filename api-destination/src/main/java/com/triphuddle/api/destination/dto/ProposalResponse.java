package com.triphuddle.api.destination.dto;

import com.triphuddle.api.destination.entity.ProposalStatus;
import com.triphuddle.api.destination.entity.ProposalType;
import com.triphuddle.api.destination.entity.TimeOfDay;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * A change to a trip Huddle AI proposed, as travellers preview it.
 *
 * @param id the ID of the proposal
 * @param planId its plan
 * @param itineraryId the itinerary it changes, or null
 * @param dayNumber the day it changes, or null
 * @param type REPLACE_DAY, ADD_ITEMS, REMOVE_ITEMS or SUGGEST_PLACES
 * @param summary what it does, in a sentence
 * @param status PROPOSED, APPLIED, REJECTED, STALE or EXPIRED
 * @param items the items it would put on the day, in order
 * @param removeItemIds the items it would take off the day
 * @param places the places it suggests
 * @param walkingKmBefore the straight-line distance between the day's places now, or null
 * @param walkingKmAfter the same with the proposal, or null
 * @param votes the travellers' votes on it
 * @param expiresAt when it can no longer be applied
 * @param createdAt when it was proposed
 * @param decidedByUserId who applied or rejected it, or null
 * @param decidedAt when, or null
 */
public record ProposalResponse(
        UUID id,
        UUID planId,
        UUID itineraryId,
        Integer dayNumber,
        ProposalType type,
        String summary,
        ProposalStatus status,
        List<Item> items,
        List<UUID> removeItemIds,
        List<PlaceRef> places,
        Double walkingKmBefore,
        Double walkingKmAfter,
        VotesResponse votes,
        Instant expiresAt,
        Instant createdAt,
        UUID decidedByUserId,
        Instant decidedAt
) {

    /**
     * An item the proposal would put on the day.
     *
     * @param position its place in the day, from 0
     * @param timeOfDay MORNING, AFTERNOON or EVENING
     * @param title its title
     * @param description what it is, or null
     * @param place the place it is about, or null
     * @param durationMinutes roughly how long, or null
     * @param tips tips, or null
     */
    public record Item(int position, TimeOfDay timeOfDay, String title, String description, PlaceRef place,
                       Integer durationMinutes, String tips) {
    }
}
