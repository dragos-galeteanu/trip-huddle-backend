package com.triphuddle.api.chat.dto;

/**
 * The kinds of real-time event a client receives on its user topic, or staff on the support queue topic; not
 * all of them are about chat.
 */
public enum ChatEventType {
    MESSAGE_CREATED,
    MESSAGE_UPDATED,
    MESSAGE_DELETED,
    REACTIONS_UPDATED,
    READ_RECEIPT,
    TYPING,
    CONVERSATION_UPDATED,
    // Only on the support queue topic, with the ticket as staff see it.
    TICKET_UPDATED,
    // From api-destination, with no conversation: the payload is the ItineraryFinishedEvent.
    ITINERARY_FINISHED,
    // From api-destination, with no conversation: the payload is the TripActivityEvent. Clients refetch or patch
    // that plan or itinerary, and drop an event whose params.version is not above the copy they hold.
    TRIP_UPDATED,
    // A fellow traveller is viewing a trip, or stopped; the payload is a PresencePayload. Never stored.
    PRESENCE,
    // An entry of the user's activity feed, new or (for collapsed votes) updated; the payload is an
    // ActivityResponse, to add or replace by its ID.
    ACTIVITY_CREATED,
    // The user marked their feed seen on another device; the payload is ActivityUnreadResponse.
    ACTIVITY_SEEN,
    // From api-expense, with no conversation: the payload is the ExpenseChangedEvent. Clients refetch that trip's
    // expenses and balances.
    EXPENSES_UPDATED
}
