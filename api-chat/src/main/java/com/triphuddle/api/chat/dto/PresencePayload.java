package com.triphuddle.api.chat.dto;

import java.time.Instant;
import java.util.UUID;

/**
 * Payload of a {@code PRESENCE} event: a fellow traveller is viewing a trip, or stopped.
 *
 * @param userId who
 * @param context what they are viewing: "trip-plan:&lt;planId&gt;"
 * @param isViewing false when they left
 * @param expiresAt when to stop showing them if no newer heartbeat comes
 */
public record PresencePayload(UUID userId, String context, boolean isViewing, Instant expiresAt) {
}
