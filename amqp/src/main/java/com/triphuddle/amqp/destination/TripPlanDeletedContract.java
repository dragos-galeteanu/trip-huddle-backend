package com.triphuddle.amqp.destination;

/**
 * Names for {@link TripPlanDeletedEvent}. It is published once to a fanout exchange, and each consuming service
 * reads its own queue bound to it: {@code CHAT_} api-chat's.
 */
public class TripPlanDeletedContract {
    public static final String TRIP_PLAN_DELETED_EXCHANGE_NAME = "destination.trip-plan.deleted.exchange";
    public static final String TRIP_PLAN_DELETED_CHAT_QUEUE_NAME = "destination.trip-plan.deleted.chat.queue";
    public static final String TRIP_PLAN_DELETED_CHAT_DLQ_NAME = "destination.trip-plan.deleted.chat.dlq";
    public static final String TRIP_PLAN_DELETED_EXPENSE_QUEUE_NAME = "destination.trip-plan.deleted.expense.queue";
    public static final String TRIP_PLAN_DELETED_EXPENSE_DLQ_NAME = "destination.trip-plan.deleted.expense.dlq";
}
