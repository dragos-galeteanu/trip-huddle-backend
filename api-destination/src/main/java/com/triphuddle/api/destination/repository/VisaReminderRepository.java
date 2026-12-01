package com.triphuddle.api.destination.repository;

import com.triphuddle.api.destination.entity.VisaReminder;
import com.triphuddle.common.repository.BaseJpaRepository;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.UUID;

/**
 * Data access for {@link VisaReminder}.
 */
@Repository
public interface VisaReminderRepository extends BaseJpaRepository<VisaReminder, UUID> {

    /**
     * Check if a traveller was reminded about a plan since a moment.
     *
     * @param planId the plan
     * @param userId the traveller
     * @param since the start of the window
     * @return true if they were
     */
    boolean existsByPlanIdAndUserIdAndCreatedAtAfter(UUID planId, UUID userId, Instant since);
}
