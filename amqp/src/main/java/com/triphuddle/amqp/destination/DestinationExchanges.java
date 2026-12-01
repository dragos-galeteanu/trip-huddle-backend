package com.triphuddle.amqp.destination;

import java.util.List;
import java.util.Map;

/**
 * Every destination exchange and the queues bound to it, one per consuming service.
 * {@code RabbitMQConfig} declares each as a durable fanout exchange with these queues bound to it.
 */
public class DestinationExchanges {
    public static final Map<String, List<String>> BINDINGS = Map.of(
            ItineraryFinishedContract.ITINERARY_FINISHED_EXCHANGE_NAME, List.of(
                    ItineraryFinishedContract.ITINERARY_FINISHED_CHAT_QUEUE_NAME,
                    ItineraryFinishedContract.ITINERARY_FINISHED_USER_QUEUE_NAME),
            TripPlanChangedContract.TRIP_PLAN_CHANGED_EXCHANGE_NAME, List.of(
                    TripPlanChangedContract.TRIP_PLAN_CHANGED_CHAT_QUEUE_NAME,
                    TripPlanChangedContract.TRIP_PLAN_CHANGED_EXPENSE_QUEUE_NAME),
            TripPlanDeletedContract.TRIP_PLAN_DELETED_EXCHANGE_NAME, List.of(
                    TripPlanDeletedContract.TRIP_PLAN_DELETED_CHAT_QUEUE_NAME,
                    TripPlanDeletedContract.TRIP_PLAN_DELETED_EXPENSE_QUEUE_NAME),
            TripActivityContract.TRIP_ACTIVITY_EXCHANGE_NAME, List.of(
                    TripActivityContract.TRIP_ACTIVITY_CHAT_QUEUE_NAME)
    );
}
