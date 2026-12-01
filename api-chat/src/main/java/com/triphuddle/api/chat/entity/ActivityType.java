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
    // A comment was written on an item; params: itemId, dayNumber, planTitle, itemTitle.
    COMMENT_CREATED,
    // Votes were cast; collapsed per voter and trip over 10 minutes; params: targetType, up, down, planTitle,
    // itemTitle (the last one voted on).
    VOTE_CHANGED,
    // Someone joined the group; no params.
    MEMBER_JOINED,
    // A trip plan was created; params: title, startDate, endDate.
    TRIP_CREATED,
    // A trip plan was changed; collapsed per trip over 10 minutes, showing the latest; params: title, startDate,
    // endDate, placeIds (comma-separated).
    PLAN_UPDATED,
    // A trip plan was deleted; params: title.
    PLAN_DELETED,
    // An itinerary is being written; params: planTitle.
    ITINERARY_STARTED,
    // A poll was sent in a group's chat; params: question, conversationId, messageId.
    POLL_CREATED,
    // An expense was recorded; params: title, amountMinor, currency.
    EXPENSE_ADDED,
    // A settlement was recorded; params: amountMinor, currency.
    SETTLEMENT_RECORDED
}
