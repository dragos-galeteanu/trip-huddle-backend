package com.triphuddle.api.user.service;

import com.triphuddle.amqp.RabbitMQMessageProducer;
import com.triphuddle.amqp.notification.NotificationType;
import com.triphuddle.amqp.user.UserNotificationSettingsUpdatedContract;
import com.triphuddle.amqp.user.UserNotificationSettingsUpdatedEvent;
import com.triphuddle.api.user.dto.NotificationSettingResponse;
import com.triphuddle.api.user.dto.UpdateNotificationSettingsRequest;
import com.triphuddle.api.user.entity.UserNotificationSettings;
import com.triphuddle.api.user.repository.UserNotificationSettingsRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Which notifications each user gets, by kind and channel. Emails are checked here before api-user sends them;
 * pushes are checked by {@code notification}, which keeps a copy of the pushes each user turned off.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationSettingsService {

    private final UserNotificationSettingsRepository repository;
    private final RabbitMQMessageProducer messageProducer;

    /**
     * Get every kind of notification and whether the user gets it, by channel.
     *
     * @param userId the user
     * @return one setting per kind, in a fixed order
     */
    public List<NotificationSettingResponse> get(UUID userId) {
        UserNotificationSettings settings = repository.findByUserId(userId).orElseGet(UserNotificationSettings::new);
        return Arrays.stream(NotificationType.values()).map(type -> new NotificationSettingResponse(type,
                !settings.getDisabledPush().contains(type.name()),
                type.isEmailSent() ? !settings.getDisabledEmail().contains(type.name()) : null)).toList();
    }

    /**
     * Change some of a user's settings and tell {@code notification} which pushes are now off.
     *
     * @param userId the user
     * @param request the kinds and channels to change
     * @return every setting, as changed
     */
    public List<NotificationSettingResponse> update(UUID userId, UpdateNotificationSettingsRequest request) {
        for (UpdateNotificationSettingsRequest.Setting setting : request.getSettings()) {
            if (setting.getIsEmailEnabled() != null && !setting.getType().isEmailSent()) {
                throw new IllegalStateException("%s has no email to turn on or off".formatted(setting.getType()));
            }
        }
        UserNotificationSettings settings = repository.findByUserId(userId).orElseGet(() -> {
            UserNotificationSettings created = new UserNotificationSettings();
            created.setUserId(userId);
            return created;
        });
        for (UpdateNotificationSettingsRequest.Setting setting : request.getSettings()) {
            String type = setting.getType().name();
            if (setting.getIsPushEnabled() != null) {
                toggle(settings.getDisabledPush(), type, setting.getIsPushEnabled());
            }
            if (setting.getIsEmailEnabled() != null) {
                toggle(settings.getDisabledEmail(), type, setting.getIsEmailEnabled());
            }
        }
        Instant now = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        settings.setChangedAt(now);
        try {
            repository.save(settings);
        } catch (DuplicateKeyException e) {
            // A first save racing another from the same user: the other won; this change is asked again.
            throw new IllegalStateException("Your settings changed meanwhile; try again");
        }
        publish(userId, List.copyOf(settings.getDisabledPush()), now);
        log.info("Notification settings changed [userId={}, pushOff={}, emailOff={}]", userId,
                settings.getDisabledPush().size(), settings.getDisabledEmail().size());
        return get(userId);
    }

    /**
     * Check if a user gets a kind of notification by email.
     *
     * @param userId the user
     * @param type the kind
     * @return false only if they turned that email off
     */
    public boolean isEmailEnabled(UUID userId, NotificationType type) {
        return repository.findByUserId(userId).map(settings -> !settings.getDisabledEmail().contains(type.name()))
                .orElse(true);
    }

    /**
     * Forget a deleted user's settings, here and in {@code notification}.
     *
     * @param userId the user
     */
    public void deleteForUser(UUID userId) {
        if (repository.deleteByUserId(userId) > 0) {
            publish(userId, List.of(), Instant.now().truncatedTo(ChronoUnit.MILLIS));
        }
    }

    private void publish(UUID userId, List<String> disabledPush, Instant changedAt) {
        messageProducer.publishAfterCommit(new UserNotificationSettingsUpdatedEvent(userId, disabledPush, changedAt),
                "", UserNotificationSettingsUpdatedContract.USER_NOTIFICATION_SETTINGS_UPDATED_QUEUE_NAME);
    }

    private static void toggle(Set<String> disabled, String type, boolean isEnabled) {
        if (isEnabled) {
            disabled.remove(type);
        } else {
            disabled.add(type);
        }
    }
}
