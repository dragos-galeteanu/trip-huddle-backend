package com.triphuddle.api.group.service;

/**
 * The codes this service's refusals carry in the error body's {@code code}, for clients to branch on.
 */
public final class GroupErrorCodes {

    // the address already has a pending invitation to the group.
    public static final String INVITATION_PENDING = "INVITATION_PENDING";

    // the invitation expired.
    public static final String INVITATION_EXPIRED = "INVITATION_EXPIRED";

    // the invitation was already answered, canceled or is no longer valid.
    public static final String INVITATION_CLOSED = "INVITATION_CLOSED";

    // the user is already a member of the group.
    public static final String ALREADY_A_MEMBER = "ALREADY_A_MEMBER";

    // the change would leave the group without an Admin.
    public static final String LAST_ADMIN = "LAST_ADMIN";

    private GroupErrorCodes() {
    }
}
