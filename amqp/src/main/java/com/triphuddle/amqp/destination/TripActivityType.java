package com.triphuddle.amqp.destination;

/**
 * What happened to a trip, in a {@link TripActivityEvent}. Consumers ignore the ones they don't handle.
 */
public enum TripActivityType {
    // The plan's title, dates or destinations were changed; params: title, startDate, endDate, placeIds
    // (comma-separated). Sent with every save, whether or not anything differs.
    PLAN_UPDATED,
    // The plan was deleted; params: title. Sent to the travellers it had.
    PLAN_DELETED,
    // An itinerary was asked for and is being written; params: planTitle.
    ITINERARY_STARTED,
    // Items reordered, added or removed by hand; params: dayNumber, version, planTitle, and itemTitle for an item
    // added or removed.
    ITINERARY_EDITED,
    // A day's rewrite was asked for; params: dayNumber.
    DAY_REWRITE_STARTED,
    // A day was rewritten; params: dayNumber, version.
    DAY_REWRITTEN,
    // A day's rewrite failed or took too long, so the day stays as it was; params: dayNumber.
    DAY_REWRITE_FAILED,
    // Votes on an item, destination or proposal changed; params: targetType, up, down, planTitle, and itemTitle (the
    // item's title, the destination's name or the proposal's summary).
    VOTE_CHANGED,
    // A comment was written; params: itemId, dayNumber, preview, planTitle, itemTitle.
    COMMENT_CREATED,
    // A comment was edited, deleted, hidden or shown again; params: itemId, dayNumber, planTitle, and itemTitle
    // unless the comment waits on its day.
    COMMENT_UPDATED,
    COMMENT_DELETED,
    // Huddle AI proposed a change; params: proposalType, dayNumber, conversationId.
    PROPOSAL_CREATED,
    // A traveller applied a proposal; params: dayNumber, version, proposalType.
    PROPOSAL_APPLIED,
    // A traveller rejected a proposal; params: proposalType.
    PROPOSAL_REJECTED,
    // A proposal's day changed before it was applied, so it can't be any more; params: proposalType.
    PROPOSAL_STALE,
    // A proposal was left open for 48 hours; no actor; params: proposalType.
    PROPOSAL_EXPIRED
}
