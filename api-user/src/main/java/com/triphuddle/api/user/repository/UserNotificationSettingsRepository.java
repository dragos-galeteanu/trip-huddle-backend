package com.triphuddle.api.user.repository;

import com.triphuddle.api.user.entity.UserNotificationSettings;
import com.triphuddle.common.repository.BaseMongoRepository;
import org.bson.types.ObjectId;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

/**
 * Data access for {@link UserNotificationSettings}.
 */
@Repository
public interface UserNotificationSettingsRepository extends BaseMongoRepository<UserNotificationSettings, ObjectId> {

    /**
     * Find a user's settings.
     *
     * @param userId the user
     * @return their settings, or empty if they never changed any
     */
    Optional<UserNotificationSettings> findByUserId(UUID userId);

    /**
     * Forget a user's settings.
     *
     * @param userId the user
     * @return how many were removed
     */
    long deleteByUserId(UUID userId);
}
