package com.triphuddle.api.user.repository;

import java.util.UUID;

/**
 * A user's name and picture as stored, before an uploaded picture's path becomes a signed URL.
 *
 * @param id the ID of the user
 * @param firstName the first name
 * @param lastName the last name
 * @param profilePictureUrl the linked picture, or null
 * @param profilePictureSmallPath the small uploaded picture, or null
 */
public record UserSummaryRow(UUID id, String firstName, String lastName, String profilePictureUrl,
                             String profilePictureSmallPath) {
}
