package com.triphuddle.api.chat.entity;

/**
 * What an entry of the activity feed records. Clients write the text in their own language from the type and
 * {@code params}.
 */
public enum ActivityType {
    // An itinerary was written; params: planTitle, dayCount.
    ITINERARY_READY,
    // An itinerary couldn't be written; params: planTitle.
    ITINERARY_FAILED,
    // A day was rewritten; params: dayNumber.
    DAY_REWRITTEN,
    // A Huddle AI proposal was applied; params: dayNumber, proposalType.
    PROPOSAL_APPLIED,
    // A comment was written on an item; params: itemId, dayNumber, planTitle.
    COMMENT_CREATED,
    // Votes were cast; collapsed per voter and trip over 10 minutes; params: targetType, up, down.
    VOTE_CHANGED,
    // Someone joined the group; no params.
    MEMBER_JOINED,
    // A trip plan was created; params: title, startDate, endDate.
    TRIP_CREATED,
    // An expense was recorded; params: title, amountMinor, currency.
    EXPENSE_ADDED,
    // A settlement was recorded; params: amountMinor, currency.
    SETTLEMENT_RECORDED
}
