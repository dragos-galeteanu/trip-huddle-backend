package com.triphuddle.amqp.user;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Published when a user changes which notifications they get, for {@code notification} to skip the pushes they
 * turned off. Emails are checked by api-user itself.
 *
 * @param userId the user
 * @param disabledPushTypes the {@code NotificationType} names whose pushes they turned off; empty for all on, as
 *                          after the user is deleted
 * @param changedAt when, so a late copy doesn't undo a newer one
 */
public record UserNotificationSettingsUpdatedEvent(UUID userId, List<String> disabledPushTypes, Instant changedAt) {
}
