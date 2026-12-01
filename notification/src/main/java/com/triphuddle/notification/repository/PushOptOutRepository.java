package com.triphuddle.notification.repository;

import com.triphuddle.notification.entity.PushOptOut;
import org.bson.types.ObjectId;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Data access for {@link PushOptOut}.
 */
@Repository
public interface PushOptOutRepository extends MongoRepository<PushOptOut, ObjectId> {

    /**
     * Find a user's opt-outs.
     *
     * @param userId the user
     * @return their opt-outs, or empty if they turned no push off
     */
    Optional<PushOptOut> findByUserId(UUID userId);

    /**
     * Find which of some users turned a kind of push off.
     *
     * @param userIds the users
     * @param type the kind, a {@code NotificationType} name
     * @return the opt-outs of those who did
     */
    List<PushOptOut> findByUserIdInAndDisabledTypesContains(Collection<UUID> userIds, String type);
}
