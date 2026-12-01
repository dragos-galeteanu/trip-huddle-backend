package com.triphuddle.api.chat.dto;

import com.triphuddle.api.chat.entity.ActivityType;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * An entry of the caller's activity feed.
 *
 * @param id the ID of the entry
 * @param type what happened
 * @param groupId the group, or null
 * @param planId the trip plan, or null
 * @param actorUserId who did it, or null when nobody did (an AI answer)
 * @param targetId what it happened to, or null
 * @param params details for the text, by name; see {@code ActivityType}
 * @param count how many events it stands for; more than 1 for collapsed votes
 * @param occurredAt when it last happened
 */
public record ActivityResponse(
        String id,
        ActivityType type,
        UUID groupId,
        UUID planId,
        UUID actorUserId,
        UUID targetId,
        Map<String, String> params,
        int count,
        Instant occurredAt
) {
}
