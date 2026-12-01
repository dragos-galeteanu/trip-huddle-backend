package com.triphuddle.amqp.destination;

/**
 * Names for {@link TravelDocumentsReminderRequestedEvent}, which only api-user reads, to send the email.
 */
public class TravelDocumentsReminderRequestedContract {
    public static final String TRAVEL_DOCUMENTS_REMINDER_REQUESTED_QUEUE_NAME =
            "destination.travel-documents.reminder.requested.queue";
    public static final String TRAVEL_DOCUMENTS_REMINDER_REQUESTED_DLQ_NAME =
            "destination.travel-documents.reminder.requested.dlq";
}
