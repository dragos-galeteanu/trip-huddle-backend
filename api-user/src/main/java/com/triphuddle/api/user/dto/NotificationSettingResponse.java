package com.triphuddle.api.user.dto;

import com.triphuddle.amqp.notification.NotificationType;

/**
 * Whether a user gets one kind of notification, by channel.
 *
 * @param type the kind of notification
 * @param isPushEnabled true if it is pushed to their devices
 * @param isEmailEnabled true if it is emailed; null for a kind that has no email
 */
public record NotificationSettingResponse(NotificationType type, boolean isPushEnabled, Boolean isEmailEnabled) {
}
