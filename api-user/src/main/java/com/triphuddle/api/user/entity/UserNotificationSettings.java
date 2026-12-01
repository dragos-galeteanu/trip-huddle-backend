package com.triphuddle.api.user.entity;

import com.triphuddle.common.entity.BaseMongoDocument;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * The notifications a user turned off, by channel; everything not listed is on. A user without a document gets all.
 */
@Document(collection = "user_notification_settings")
@Data
@EqualsAndHashCode(callSuper = true)
@NoArgsConstructor
public class UserNotificationSettings extends BaseMongoDocument {

    @Indexed(name = "uk_notification_settings_user", unique = true)
    private UUID userId;

    // NotificationType names whose pushes are off.
    private Set<String> disabledPush = new HashSet<>();

    // NotificationType names whose emails are off.
    private Set<String> disabledEmail = new HashSet<>();

    private Instant changedAt;
}
