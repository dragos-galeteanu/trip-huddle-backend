package com.triphuddle.notification.service;

import com.triphuddle.amqp.user.UserNotificationSettingsUpdatedEvent;
import com.triphuddle.notification.entity.PushOptOut;
import com.triphuddle.notification.repository.PushOptOutRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Keeps the pushes each user turned off, and leaves those users out of such pushes.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PushOptOutService {

    private final PushOptOutRepository repository;

    /**
     * Apply a user's new settings, unless a newer copy is already kept; no push off at all removes the copy.
     *
     * @param event the user's settings
     */
    public void apply(UserNotificationSettingsUpdatedEvent event) {
        PushOptOut current = repository.findByUserId(event.userId()).orElse(null);
        if (current != null && current.getChangedAt() != null && event.changedAt() != null
                && !event.changedAt().isAfter(current.getChangedAt())) {
            log.info("Older push settings ignored [userId={}]", event.userId());
            return;
        }
        List<String> disabled = event.disabledPushTypes() == null ? List.of() : event.disabledPushTypes();
        if (disabled.isEmpty()) {
            if (current != null) {
                repository.delete(current);
            }
            return;
        }
        PushOptOut optOut = current == null ? new PushOptOut() : current;
        optOut.setUserId(event.userId());
        optOut.setDisabledTypes(new HashSet<>(disabled));
        optOut.setChangedAt(event.changedAt());
        try {
            repository.save(optOut);
        } catch (DuplicateKeyException e) {
            // Another delivery inserted first; retried, it compares times with that one.
            throw new IllegalStateException("Push settings saved meanwhile; retry", e);
        }
    }

    /**
     * Leave out the recipients who turned this kind of push off.
     *
     * @param recipients the push's recipients
     * @param type its {@code data.type}, or null for a push no setting covers
     * @return the recipients who still get it
     */
    public List<UUID> recipientsOf(Collection<UUID> recipients, String type) {
        if (type == null || recipients.isEmpty()) {
            return List.copyOf(recipients);
        }
        Set<UUID> optedOut = repository.findByUserIdInAndDisabledTypesContains(recipients, type).stream()
                .map(PushOptOut::getUserId).collect(Collectors.toSet());
        return recipients.stream().filter(userId -> !optedOut.contains(userId)).toList();
    }
}
