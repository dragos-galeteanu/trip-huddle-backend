package com.triphuddle.notification.messaging;

import com.triphuddle.amqp.user.UserNotificationSettingsUpdatedContract;
import com.triphuddle.amqp.user.UserNotificationSettingsUpdatedEvent;
import com.triphuddle.notification.service.PushOptOutService;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

/**
 * Keeps the copy of the pushes each user turned off in step with api-user.
 */
@Slf4j
@Component
@AllArgsConstructor
public class NotificationSettingsListener {

    private final PushOptOutService pushOptOutService;

    /**
     * Apply a user's notification settings.
     *
     * @param event the pushes they turned off
     */
    @RabbitListener(
            queues = UserNotificationSettingsUpdatedContract.USER_NOTIFICATION_SETTINGS_UPDATED_QUEUE_NAME,
            containerFactory = "simpleRabbitListenerContainerFactory"
    )
    public void onSettingsUpdated(UserNotificationSettingsUpdatedEvent event) {
        log.info("Received notification settings [userId={}, pushOff={}]", event.userId(),
                event.disabledPushTypes() == null ? 0 : event.disabledPushTypes().size());
        pushOptOutService.apply(event);
    }
}
