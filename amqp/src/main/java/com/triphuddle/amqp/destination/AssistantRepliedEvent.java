package com.triphuddle.amqp.destination;

import java.util.UUID;

/**
 * Published when Huddle AI has answered a request from a group's chat, or could not.
 *
 * @param requestId the request answered
 * @param conversationId the group's chat
 * @param status READY, FAILED or UNAVAILABLE
 * @param reply the answer to show, or null when there is none
 * @param proposalId a change to the trip it proposes, or null
 * @param proposalSummary what the proposal does, in a sentence, or null
 * @param reason why it is UNAVAILABLE: NOT_A_MEMBER, NO_LICENSE or BUDGET; null otherwise
 */
public record AssistantRepliedEvent(
        UUID requestId,
        UUID conversationId,
        String status,
        String reply,
        UUID proposalId,
        String proposalSummary,
        String reason
) {
}
