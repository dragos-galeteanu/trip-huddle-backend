package com.triphuddle.amqp.chat;

/**
 * Names for {@link AssistantRequestedEvent}, which only api-destination reads, to answer it.
 */
public class AssistantRequestedContract {
    public static final String ASSISTANT_REQUESTED_QUEUE_NAME = "chat.assistant.requested.queue";
    public static final String ASSISTANT_REQUESTED_DLQ_NAME = "chat.assistant.requested.dlq";
}
