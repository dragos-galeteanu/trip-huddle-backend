package com.triphuddle.api.destination.entity;

/**
 * What a Huddle AI proposal does to an itinerary's day, or SUGGEST_PLACES, which only names places to consider.
 */
public enum ProposalType {
    REPLACE_DAY,
    ADD_ITEMS,
    REMOVE_ITEMS,
    SUGGEST_PLACES
}
