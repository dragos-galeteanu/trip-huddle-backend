package com.triphuddle.amqp.destination;

/**
 * Names for {@link TripPlanChangedEvent}. It is published once to a fanout exchange, and each consuming service
 * reads its own queue bound to it: {@code CHAT_} api-chat's, which keeps a copy of plans for presence.
 */
public class TripPlanChangedContract {
    public static final String TRIP_PLAN_CHANGED_EXCHANGE_NAME = "destination.trip-plan.changed.exchange";
    public static final String TRIP_PLAN_CHANGED_CHAT_QUEUE_NAME = "destination.trip-plan.changed.chat.queue";
    public static final String TRIP_PLAN_CHANGED_CHAT_DLQ_NAME = "destination.trip-plan.changed.chat.dlq";
    public static final String TRIP_PLAN_CHANGED_EXPENSE_QUEUE_NAME = "destination.trip-plan.changed.expense.queue";
    public static final String TRIP_PLAN_CHANGED_EXPENSE_DLQ_NAME = "destination.trip-plan.changed.expense.dlq";
}
