package com.triphuddle.api.destination.entity;

/**
 * What a vote is on: an itinerary's item, one of a plan's destinations, or a Huddle AI proposal (not yet open).
 */
public enum VoteTargetType {
    ITINERARY_ITEM,
    PLAN_PLACE,
    PROPOSAL
}
