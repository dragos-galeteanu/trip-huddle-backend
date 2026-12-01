package com.triphuddle.amqp.notification;

/**
 * The notifications a user may turn off, each by channel. A push's {@code data.type} is one of these names. Emails
 * about the account, payments, invitations and support tickets are always sent and are not listed.
 */
public enum NotificationType {
    CHAT_MESSAGE(false),
    ASSISTANT_REPLY(false),
    TRIP_COMMENT(false),
    EXPENSE_CREATED(false),
    ITINERARY_FINISHED(true),
    TRAVEL_DOCUMENTS_REMINDER(true),
    EXPENSE_REMINDER(true);

    private final boolean isEmailSent;

    NotificationType(boolean isEmailSent) {
        this.isEmailSent = isEmailSent;
    }

    /**
     * Whether this notification also goes by email, so its email can be turned off too.
     *
     * @return true if it has an email
     */
    public boolean isEmailSent() {
        return isEmailSent;
    }
}
