package com.triphuddle.api.chat.dto;

import java.util.List;
import java.util.UUID;

/**
 * Someone the caller may start a private chat with: a fellow member of one of their groups.
 *
 * @param userId the user; their name and picture come from api-user's batch read
 * @param groupIds the groups whose chats they share, in ID order
 */
public record ContactResponse(
        UUID userId,
        List<UUID> groupIds
) {
}
