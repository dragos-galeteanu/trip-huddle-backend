package com.triphuddle.amqp.chat;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Published when someone asks Huddle AI something in a group's chat, for api-destination to answer.
 *
 * @param requestId the ID of the request, the same on every delivery; the answer comes back with it
 * @param conversationId the group's chat
 * @param groupId the group
 * @param requesterId who asked
 * @param planId the trip plan asked about, or null for the group's next trip
 * @param prompt what they asked
 * @param recentMessages the chat's latest messages before it, oldest first, as context
 * @param languageCode the language to answer in
 */
public record AssistantRequestedEvent(
        UUID requestId,
        UUID conversationId,
        UUID groupId,
        UUID requesterId,
        UUID planId,
        String prompt,
        List<ContextMessage> recentMessages,
        String languageCode
) {

    /**
     * A message of the chat, given to Huddle AI as context.
     *
     * @param authorId who wrote it
     * @param body its text, cut to 1,000 characters
     * @param sentAt when
     */
    public record ContextMessage(UUID authorId, String body, Instant sentAt) {
    }
}
