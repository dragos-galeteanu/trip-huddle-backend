package com.triphuddle.api.chat.repository;

import com.triphuddle.api.chat.entity.ChatTripPlan;
import com.triphuddle.common.repository.BaseJpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

/**
 * Data access for {@link ChatTripPlan}.
 */
@Repository
public interface ChatTripPlanRepository extends BaseJpaRepository<ChatTripPlan, UUID> {

    /**
     * Find the copy of a plan, deleted or not.
     *
     * @param planId the ID of the plan
     * @return the copy, or empty if this service never heard of the plan
     */
    Optional<ChatTripPlan> findByPlanId(UUID planId);
}
