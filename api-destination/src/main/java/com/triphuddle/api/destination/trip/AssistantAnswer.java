package com.triphuddle.api.destination.trip;

import java.util.List;

/**
 * Huddle AI's answer, as its schema shapes it.
 *
 * @param reply what to say in the chat
 * @param proposal a change to the trip, or null
 */
record AssistantAnswer(String reply, Proposal proposal) {

    /**
     * A proposed change; fields a type doesn't use are empty.
     *
     * @param type REPLACE_DAY, ADD_ITEMS, REMOVE_ITEMS or SUGGEST_PLACES
     * @param itineraryId the itinerary it changes, or empty
     * @param dayNumber the day it changes, or 0
     * @param summary what it does, in a sentence
     * @param items the items to put on the day, in order
     * @param removeItemIds the items to take off
     * @param placeIds the places to consider
     */
    record Proposal(String type, String itineraryId, int dayNumber, String summary, List<ItineraryAnswer.Item> items,
                    List<String> removeItemIds, List<String> placeIds) {
    }
}
