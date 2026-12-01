package com.triphuddle.amqp.destination;

/**
 * Names for {@link AssistantRepliedEvent}, which only api-chat reads, to fill in Huddle AI's message.
 */
public class AssistantRepliedContract {
    public static final String ASSISTANT_REPLIED_QUEUE_NAME = "destination.assistant.replied.queue";
    public static final String ASSISTANT_REPLIED_DLQ_NAME = "destination.assistant.replied.dlq";
}
