package com.triphuddle.api.destination.visa;

import com.triphuddle.api.destination.trip.TripErrorCodes;
import com.triphuddle.amqp.license.LicenseTarget;
import com.triphuddle.api.destination.entity.TravellerDocuments;
import com.triphuddle.api.destination.entity.TripPlan;
import com.triphuddle.api.destination.entity.VisaReminder;
import com.triphuddle.api.destination.repository.GroupMemberRepository;
import com.triphuddle.api.destination.repository.TravellerDocumentsRepository;
import com.triphuddle.api.destination.repository.VisaReminderRepository;
import com.triphuddle.api.destination.trip.TripNotifier;
import com.triphuddle.api.destination.trip.TripPlanService;
import com.triphuddle.common.exception.BusinessRuleException;
import com.triphuddle.common.exception.TooManyRequestsException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

/**
 * Group admins remind fellow travellers who haven't entered their travel documents, at most once a day each.
 */
@Slf4j
@Service
@Transactional
@RequiredArgsConstructor
public class VisaReminderService {

    static final Duration ONCE_EVERY = Duration.ofHours(24);

    private final VisaReminderRepository reminderRepository;
    private final TravellerDocumentsRepository documentsRepository;
    private final GroupMemberRepository groupMemberRepository;
    private final TripPlanService planService;
    private final TripNotifier notifier;
    private final Clock clock;

    /**
     * Remind a fellow traveller, by email and push, to enter their nationalities.
     *
     * @param planId the group's plan
     * @param userId the traveller to remind
     * @param requestedByUserId the group admin asking
     */
    public void remind(UUID planId, UUID userId, UUID requestedByUserId) {
        TripPlan plan = planService.find(planId);
        if (plan.getOwnerType() != LicenseTarget.GROUP
                || !groupMemberRepository.existsByGroupIdAndUserId(plan.getOwnerId(), userId)) {
            throw new IllegalStateException("Only a member of the plan's group can be reminded");
        }
        if (userId.equals(requestedByUserId)) {
            throw new IllegalStateException("You can't remind yourself");
        }
        boolean hasDocuments = documentsRepository.findByUserIdInAndDeletedAtIsNull(List.of(userId)).stream()
                .map(TravellerDocuments::getNationalities).anyMatch(nationalities -> !nationalities.isEmpty());
        if (hasDocuments) {
            throw new BusinessRuleException(TripErrorCodes.DOCUMENTS_ALREADY_ENTERED,
                    "They already entered their travel documents");
        }
        if (reminderRepository.existsByPlanIdAndUserIdAndCreatedAtAfter(planId, userId,
                clock.instant().minus(ONCE_EVERY))) {
            throw new TooManyRequestsException(TripErrorCodes.REMINDER_TOO_SOON,
                    "They were already reminded about this trip in the last 24 hours");
        }
        VisaReminder reminder = new VisaReminder();
        reminder.setPlanId(planId);
        reminder.setUserId(userId);
        reminder.setRequestedByUserId(requestedByUserId);
        reminderRepository.save(reminder);
        notifier.travelDocumentsReminder(plan, userId, requestedByUserId);
        log.info("Travel documents reminder sent [planId={}, userId={}, requestedBy={}]", planId, userId,
                requestedByUserId);
    }
}
