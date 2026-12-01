package com.triphuddle.api.destination.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.UUID;

/**
 * Request body for a comment on an itinerary item, or a reply to one; {@code parentId} is ignored on edits.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ItineraryCommentRequest {

    @NotBlank
    @Size(max = 2000)
    private String body;

    // The comment replied to, which must not be a reply itself.
    private UUID parentId;
}
