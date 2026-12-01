package com.triphuddle.api.destination.repository;

import com.triphuddle.api.destination.entity.ItineraryShare;
import com.triphuddle.common.repository.BaseJpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

/**
 * Data access for {@link ItineraryShare}.
 */
@Repository
public interface ItineraryShareRepository extends BaseJpaRepository<ItineraryShare, UUID> {

    /**
     * Find an itinerary's live link.
     *
     * @param itineraryId the itinerary
     * @return its link, unless there is none or it was revoked
     */
    Optional<ItineraryShare> findByItineraryIdAndDeletedAtIsNull(UUID itineraryId);

    /**
     * Find a live link by its token.
     *
     * @param token the token from the link
     * @return the link, unless it is unknown or revoked
     */
    Optional<ItineraryShare> findByTokenAndDeletedAtIsNull(String token);
}
