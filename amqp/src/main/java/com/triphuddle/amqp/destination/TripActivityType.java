package com.triphuddle.amqp.destination;

/**
 * What happened to a trip, in a {@link TripActivityEvent}. Some values are used only by later features (votes,
 * comments and assistant proposals); consumers ignore the ones they don't handle.
 */
public enum TripActivityType {
    // Items reordered, added or removed by hand; params: dayNumber, version.
    ITINERARY_EDITED,
    // A day's rewrite was asked for; params: dayNumber.
    DAY_REWRITE_STARTED,
    // A day was rewritten; params: dayNumber, version.
    DAY_REWRITTEN,
    // A day's rewrite failed or took too long, so the day stays as it was; params: dayNumber.
    DAY_REWRITE_FAILED,
    VOTE_CHANGED,
    COMMENT_CREATED,
    COMMENT_UPDATED,
    COMMENT_DELETED,
    PROPOSAL_CREATED,
    PROPOSAL_APPLIED,
    PROPOSAL_REJECTED
}
