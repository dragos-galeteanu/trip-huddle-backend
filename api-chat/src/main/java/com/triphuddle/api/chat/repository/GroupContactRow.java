package com.triphuddle.api.chat.repository;

import java.util.UUID;

/**
 * Someone who shares a group chat with a user, and the group.
 *
 * @param userId the other user
 * @param groupId the group whose chat they share
 */
public record GroupContactRow(UUID userId, UUID groupId) {
}
