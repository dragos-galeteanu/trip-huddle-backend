package com.triphuddle.api.group.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Request body for an upload URL for a group's picture.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class CreateGroupPictureUploadRequest {

    // image/jpeg, image/png or image/webp.
    @NotBlank
    private String contentType;

    @NotNull
    @Positive
    private Long sizeBytes;
}
