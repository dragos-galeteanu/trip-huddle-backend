package com.triphuddle.api.chat.messaging;

import com.triphuddle.amqp.destination.TripActivityContract;
import com.triphuddle.amqp.destination.TripActivityEvent;
import com.triphuddle.amqp.destination.TripActivityType;
import com.triphuddle.amqp.destination.TripPlanChangedContract;
import com.triphuddle.amqp.destination.TripPlanChangedEvent;
import com.triphuddle.amqp.destination.TripPlanDeletedContract;
import com.triphuddle.amqp.destination.TripPlanDeletedEvent;
import com.triphuddle.api.chat.dto.ChatEventType;
import com.triphuddle.api.chat.service.ActivityService;
import com.triphuddle.api.chat.service.AssistantService;
import com.triphuddle.api.chat.service.ChatEventPublisher;
import com.triphuddle.api.chat.service.PushNotificationService;
import com.triphuddle.api.chat.service.TripPlanCopyService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

/**
 * Follows api-destination's trips: keeps the copy of plans, and passes every change to a trip on to its travellers'
 * sockets.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class TripEventListener {

    private final TripPlanCopyService planCopyService;
    private final ChatEventPublisher eventPublisher;
    private final PushNotificationService pushService;
    private final ActivityService activityService;
    private final AssistantService assistantService;

    /**
     * Record a plan that was created or changed.
     *
     * @param event the plan
     */
    @RabbitListener(queues = TripPlanChangedContract.TRIP_PLAN_CHANGED_CHAT_QUEUE_NAME,
            containerFactory = "simpleRabbitListenerContainerFactory")
    public void onPlanChanged(TripPlanChangedEvent event) {
        log.info("Received trip plan changed [planId={}]", event.planId());
        planCopyService.onChanged(event);
        activityService.onTripCreated(event);
    }

    /**
     * Record a plan that was deleted.
     *
     * @param event the plan
     */
    @RabbitListener(queues = TripPlanDeletedContract.TRIP_PLAN_DELETED_CHAT_QUEUE_NAME,
            containerFactory = "simpleRabbitListenerContainerFactory")
    public void onPlanDeleted(TripPlanDeletedEvent event) {
        log.info("Received trip plan deleted [planId={}]", event.planId());
        planCopyService.onDeleted(event);
    }

    /**
     * Send a change to a trip to each traveller's user topic, record it in the feed, and show a decided proposal on
     * Huddle AI's message.
     *
     * @param event what changed
     */
    @RabbitListener(queues = TripActivityContract.TRIP_ACTIVITY_CHAT_QUEUE_NAME,
            containerFactory = "simpleRabbitListenerContainerFactory")
    public void onActivity(TripActivityEvent event) {
        log.info("Received trip activity [planId={}, type={}]", event.planId(), event.type());
        // Not in a transaction, so the publisher sends at once. A repeated delivery is sent again, with the same
        // eventId, for clients to drop.
        eventPublisher.publish(event.travellerUserIds(), ChatEventType.TRIP_UPDATED, null, event);
        if (event.type() == TripActivityType.COMMENT_CREATED) {
            // Pushed from here, so muting the group's chat silences its trip's comments too.
            pushService.notifyTripComment(event);
        }
        activityService.onTripActivity(event);
        assistantService.onProposalDecided(event);
    }
}
