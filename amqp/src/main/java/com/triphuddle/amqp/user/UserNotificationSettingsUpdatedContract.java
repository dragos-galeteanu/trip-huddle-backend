package com.triphuddle.amqp.user;

/**
 * Queue and dead-letter queue names for {@link UserNotificationSettingsUpdatedEvent}.
 */
public class UserNotificationSettingsUpdatedContract {
    public static final String USER_NOTIFICATION_SETTINGS_UPDATED_QUEUE_NAME =
            "user.notification-settings.updated.queue";
    public static final String USER_NOTIFICATION_SETTINGS_UPDATED_DLQ_NAME = "user.notification-settings.updated.dlq";
}
