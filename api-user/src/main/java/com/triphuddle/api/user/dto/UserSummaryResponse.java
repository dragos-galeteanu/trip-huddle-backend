package com.triphuddle.api.user.dto;

import java.util.UUID;

/**
 * The name and picture of a user, for showing members, participants and authors.
 *
 * @param id the ID of the user
 * @param firstName the first name of the user
 * @param lastName the last name of the user
 * @param profilePictureUrl the URL of the profile picture, or null if there is none
 */
public record UserSummaryResponse(
        UUID id,
        String firstName,
        String lastName,
        String profilePictureUrl
) {
}
