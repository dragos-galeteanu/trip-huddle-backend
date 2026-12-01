package com.triphuddle.amqp.destination;

import java.util.List;

/** Every queue the destination contracts define, declared on the broker by {@code RabbitMQConfig}. */
public class DestinationQueues {
    public static final List<String> QUEUE_NAMES = List.of(
            ItineraryFinishedContract.ITINERARY_FINISHED_CHAT_QUEUE_NAME,
            ItineraryFinishedContract.ITINERARY_FINISHED_CHAT_DLQ_NAME,
            ItineraryFinishedContract.ITINERARY_FINISHED_USER_QUEUE_NAME,
            ItineraryFinishedContract.ITINERARY_FINISHED_USER_DLQ_NAME,
            TripPlanChangedContract.TRIP_PLAN_CHANGED_CHAT_QUEUE_NAME,
            TripPlanChangedContract.TRIP_PLAN_CHANGED_CHAT_DLQ_NAME,
            TripPlanDeletedContract.TRIP_PLAN_DELETED_CHAT_QUEUE_NAME,
            TripPlanDeletedContract.TRIP_PLAN_DELETED_CHAT_DLQ_NAME,
            TripActivityContract.TRIP_ACTIVITY_CHAT_QUEUE_NAME,
            TripActivityContract.TRIP_ACTIVITY_CHAT_DLQ_NAME,
            TravelDocumentsReminderRequestedContract.TRAVEL_DOCUMENTS_REMINDER_REQUESTED_QUEUE_NAME,
            TravelDocumentsReminderRequestedContract.TRAVEL_DOCUMENTS_REMINDER_REQUESTED_DLQ_NAME,
            AssistantRepliedContract.ASSISTANT_REPLIED_QUEUE_NAME,
            AssistantRepliedContract.ASSISTANT_REPLIED_DLQ_NAME
    );
}
