package com.triphuddle.api.chat.service;

import com.triphuddle.amqp.destination.TripPlanChangedEvent;
import com.triphuddle.amqp.destination.TripPlanDeletedEvent;
import com.triphuddle.api.chat.entity.ChatTripPlan;
import com.triphuddle.api.chat.repository.ChatTripPlanRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

/**
 * Keeps the copy of api-destination's trip plans. Repeated and out-of-order events do no harm: the latest
 * {@code changedAt} wins, and a deleted plan stays deleted.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class TripPlanCopyService {

    private final ChatTripPlanRepository planRepository;

    /**
     * Record a plan that was created or changed.
     *
     * @param event the plan
     */
    public void onChanged(TripPlanChangedEvent event) {
        ChatTripPlan plan = planRepository.findByPlanId(event.planId()).orElseGet(ChatTripPlan::new);
        if (plan.getDeletedAt() != null
                || plan.getChangedAt() != null && !event.changedAt().isAfter(plan.getChangedAt())) {
            log.info("Trip plan change ignored as stale [planId={}]", event.planId());
            return;
        }
        plan.setPlanId(event.planId());
        plan.setOwnerType(event.ownerType());
        plan.setOwnerId(event.ownerId());
        plan.setGroupId(event.groupId());
        plan.setChangedAt(event.changedAt());
        planRepository.save(plan);
        log.info("Trip plan recorded [planId={}, ownerType={}]", event.planId(), event.ownerType());
    }

    /**
     * Mark a plan deleted, even one this service never heard of, so a late change cannot bring it back.
     *
     * @param event the deleted plan
     */
    public void onDeleted(TripPlanDeletedEvent event) {
        ChatTripPlan plan = planRepository.findByPlanId(event.planId()).orElse(null);
        if (plan == null) {
            // Heard of only by its deletion: no owner is known, and the row only stops a late change bringing it back.
            plan = new ChatTripPlan();
            plan.setPlanId(event.planId());
            plan.setGroupId(event.groupId());
            plan.setChangedAt(event.changedAt());
        }
        if (plan.getDeletedAt() == null) {
            plan.setDeletedAt(event.changedAt());
            planRepository.save(plan);
            log.info("Trip plan deleted [planId={}]", event.planId());
        }
    }

    /**
     * Find a plan that exists.
     *
     * @param planId the ID of the plan
     * @return the plan, or empty if it is unknown or deleted
     */
    @Transactional(readOnly = true)
    public Optional<ChatTripPlan> findLive(UUID planId) {
        return planRepository.findByPlanId(planId).filter(plan -> plan.getDeletedAt() == null);
    }
}
