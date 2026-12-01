package com.triphuddle.api.destination.trip;

import com.triphuddle.amqp.RabbitMQMessageProducer;
import com.triphuddle.amqp.destination.ItineraryFinishedContract;
import com.triphuddle.amqp.destination.ItineraryFinishedEvent;
import com.triphuddle.amqp.destination.TravelDocumentsReminderRequestedContract;
import com.triphuddle.amqp.destination.TravelDocumentsReminderRequestedEvent;
import com.triphuddle.amqp.destination.TripActivityContract;
import com.triphuddle.amqp.destination.TripActivityEvent;
import com.triphuddle.amqp.destination.TripActivityType;
import com.triphuddle.amqp.destination.TripPlanChangedContract;
import com.triphuddle.amqp.destination.TripPlanChangedEvent;
import com.triphuddle.amqp.destination.TripPlanDeletedContract;
import com.triphuddle.amqp.destination.TripPlanDeletedEvent;
import com.triphuddle.amqp.license.LicenseTarget;
import com.triphuddle.amqp.notification.NotificationPushContract;
import com.triphuddle.amqp.notification.SendPushRequest;
import com.triphuddle.api.destination.config.TripProperties;
import com.triphuddle.api.destination.entity.Itinerary;
import com.triphuddle.api.destination.entity.ItineraryStatus;
import com.triphuddle.api.destination.entity.TripPlan;
import com.triphuddle.api.destination.repository.GroupMemberRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Tells other services about trips: an itinerary ready or failed (the travellers' sockets through api-chat, a push to
 * the one who asked and, when ready, an email through api-user), plans changed or deleted, and every change to a
 * trip for the travellers to see live. Everything is published once the transaction commits.
 */
@Component
@RequiredArgsConstructor
public class TripNotifier {

    private final RabbitMQMessageProducer messageProducer;
    private final GroupMemberRepository groupMemberRepository;
    private final TripProperties properties;

    /**
     * Tell the travellers an itinerary finished, once the transaction commits.
     *
     * @param itinerary the itinerary, READY or FAILED
     */
    public void itineraryFinished(Itinerary itinerary) {
        TripPlan plan = itinerary.getPlan();
        List<UUID> travellers = travellersOf(plan);
        boolean isReady = itinerary.getStatus() == ItineraryStatus.READY;
        String planUrl = properties.planUrl().replace("{planId}", plan.getId().toString());
        ItineraryFinishedEvent event = new ItineraryFinishedEvent(itinerary.getId(), plan.getId(), plan.getTitle(),
                itinerary.getStatus().name(), travellers, itinerary.getRequestedByUserId(), plan.getStartDate(),
                plan.dayCount(), planUrl);
        SendPushRequest push = new SendPushRequest(List.of(itinerary.getRequestedByUserId()),
                isReady ? "Your itinerary is ready" : "Your itinerary couldn't be written",
                isReady ? plan.getTitle() + ": " + plan.dayCount() + " days planned" : plan.getTitle() + ": try again",
                Map.of("type", "ITINERARY_FINISHED", "planId", plan.getId().toString(),
                        "itineraryId", itinerary.getId().toString(), "status", itinerary.getStatus().name()));
        messageProducer.publishAfterCommit(event, ItineraryFinishedContract.ITINERARY_FINISHED_EXCHANGE_NAME, "");
        messageProducer.publishAfterCommit(push, "", NotificationPushContract.PUSH_QUEUE_NAME);
    }

    /**
     * Tell other services a plan was created or changed.
     *
     * @param plan the plan, saved
     * @param isCreated whether it was just created
     */
    public void planChanged(TripPlan plan, boolean isCreated) {
        messageProducer.publishAfterCommit(new TripPlanChangedEvent(plan.getId(), plan.getOwnerType().name(),
                        plan.getOwnerId(), groupIdOf(plan), plan.getTitle(), plan.getStartDate(), plan.getEndDate(),
                        travellersOf(plan), isCreated, now()),
                TripPlanChangedContract.TRIP_PLAN_CHANGED_EXCHANGE_NAME, "");
    }

    /**
     * Tell other services a plan was deleted.
     *
     * @param plan the plan
     */
    public void planDeleted(TripPlan plan) {
        messageProducer.publishAfterCommit(new TripPlanDeletedEvent(plan.getId(), groupIdOf(plan), now()),
                TripPlanDeletedContract.TRIP_PLAN_DELETED_EXCHANGE_NAME, "");
    }

    /**
     * Tell the travellers something changed in their trip.
     *
     * @param itinerary the itinerary it concerns
     * @param actorUserId who did it, or null
     * @param type what happened
     * @param targetId what it happened to, or null
     * @param params details for the client, by name
     */
    public void activity(Itinerary itinerary, UUID actorUserId, TripActivityType type, UUID targetId,
                         Map<String, String> params) {
        activity(itinerary.getPlan(), itinerary.getId(), actorUserId, type, targetId, params);
    }

    /**
     * Tell the travellers something changed in their trip.
     *
     * @param plan the plan
     * @param itineraryId the itinerary it concerns, or null
     * @param actorUserId who did it, or null
     * @param type what happened
     * @param targetId what it happened to, or null
     * @param params details for the client, by name
     */
    public void activity(TripPlan plan, UUID itineraryId, UUID actorUserId, TripActivityType type, UUID targetId,
                         Map<String, String> params) {
        messageProducer.publishAfterCommit(new TripActivityEvent(UUID.randomUUID(), plan.getId(), itineraryId,
                        groupIdOf(plan), actorUserId, travellersOf(plan), type, targetId, Map.copyOf(params), now()),
                TripActivityContract.TRIP_ACTIVITY_EXCHANGE_NAME, "");
    }

    /**
     * Add what a feed entry shows without another call: the plan's title and, when known, the item's.
     *
     * @param plan the plan
     * @param itemTitle the title of the item, place or proposal the change is about, or null
     * @param params the other details
     * @return the details with the titles added
     */
    public static Map<String, String> titled(TripPlan plan, String itemTitle, Map<String, String> params) {
        Map<String, String> titled = new HashMap<>(params);
        if (plan.getTitle() != null) {
            titled.put("planTitle", plan.getTitle());
        }
        if (itemTitle != null) {
            titled.put("itemTitle", itemTitle);
        }
        return titled;
    }

    /**
     * Ask api-user to email a traveller to enter their travel documents, and push them the same.
     *
     * @param plan the plan
     * @param userId the traveller
     * @param requestedByUserId the group admin asking
     */
    public void travelDocumentsReminder(TripPlan plan, UUID userId, UUID requestedByUserId) {
        String planUrl = properties.planUrl().replace("{planId}", plan.getId().toString());
        messageProducer.publishAfterCommit(new TravelDocumentsReminderRequestedEvent(plan.getId(), plan.getTitle(),
                        userId, requestedByUserId, plan.getStartDate(), planUrl), "",
                TravelDocumentsReminderRequestedContract.TRAVEL_DOCUMENTS_REMINDER_REQUESTED_QUEUE_NAME);
        messageProducer.publishAfterCommit(new SendPushRequest(List.of(userId), "Add your travel documents",
                        plan.getTitle() + ": your group needs them to check visas",
                        Map.of("type", "TRAVEL_DOCUMENTS_REMINDER", "planId", plan.getId().toString())),
                "", NotificationPushContract.PUSH_QUEUE_NAME);
    }

    /**
     * Find who shares a plan now: its user, or its group's members as this service last heard of them.
     *
     * @param plan the plan
     * @return the IDs of the travellers
     */
    public List<UUID> travellersOf(TripPlan plan) {
        return plan.getOwnerType() == LicenseTarget.USER ? List.of(plan.getOwnerId())
                : groupMemberRepository.findUserIdsByGroupId(plan.getOwnerId());
    }

    private static UUID groupIdOf(TripPlan plan) {
        return plan.getOwnerType() == LicenseTarget.GROUP ? plan.getOwnerId() : null;
    }

    // Microseconds, as consumers store it in PostgreSQL and compare a later copy against it.
    private static Instant now() {
        return Instant.now().truncatedTo(ChronoUnit.MICROS);
    }
}
