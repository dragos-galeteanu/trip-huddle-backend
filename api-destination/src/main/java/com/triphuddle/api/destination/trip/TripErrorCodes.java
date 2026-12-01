package com.triphuddle.api.destination.trip;

/**
 * The codes this service's refusals carry in the error body's {@code code}, for clients to branch on.
 */
public final class TripErrorCodes {

    // an itinerary is still being written for the plan.
    public static final String ITINERARY_IN_PROGRESS = "ITINERARY_IN_PROGRESS";

    // no current license gives this the entitlement it needs.
    public static final String NO_LICENSE = "NO_LICENSE";

    // this month's itineraries are used up; see the access endpoint for when they reset.
    public static final String QUOTA_USED_UP = "QUOTA_USED_UP";

    // the day is being rewritten.
    public static final String DAY_REWRITE_IN_PROGRESS = "DAY_REWRITE_IN_PROGRESS";

    // AI planning and questions are paused for today, for everyone: the day's token budget is spent (429).
    public static final String AI_PAUSED = "AI_PAUSED";

    // The caller used today's share of AI requests (429).
    public static final String AI_DAILY_LIMIT = "AI_DAILY_LIMIT";

    // the itinerary is not READY.
    public static final String ITINERARY_NOT_READY = "ITINERARY_NOT_READY";

    // the proposal was already applied, rejected, or became stale or expired.
    public static final String PROPOSAL_CLOSED = "PROPOSAL_CLOSED";

    // the day changed since the proposal was made (409).
    public static final String PROPOSAL_STALE = "PROPOSAL_STALE";

    // the proposal expired (409).
    public static final String PROPOSAL_EXPIRED = "PROPOSAL_EXPIRED";

    // the traveller already entered their travel documents.
    public static final String DOCUMENTS_ALREADY_ENTERED = "DOCUMENTS_ALREADY_ENTERED";

    // the same reminder was sent in the last 24 hours (429).
    public static final String REMINDER_TOO_SOON = "REMINDER_TOO_SOON";

    private TripErrorCodes() {
    }
}
