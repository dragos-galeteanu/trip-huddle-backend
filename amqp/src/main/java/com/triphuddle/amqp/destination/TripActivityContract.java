package com.triphuddle.amqp.destination;

/**
 * Names for {@link TripActivityEvent}. It is published once to a fanout exchange, and each consuming service reads
 * its own queue bound to it: {@code CHAT_} api-chat's, which tells the travellers' sockets.
 */
public class TripActivityContract {
    public static final String TRIP_ACTIVITY_EXCHANGE_NAME = "destination.trip.activity.exchange";
    public static final String TRIP_ACTIVITY_CHAT_QUEUE_NAME = "destination.trip.activity.chat.queue";
    public static final String TRIP_ACTIVITY_CHAT_DLQ_NAME = "destination.trip.activity.chat.dlq";
}
