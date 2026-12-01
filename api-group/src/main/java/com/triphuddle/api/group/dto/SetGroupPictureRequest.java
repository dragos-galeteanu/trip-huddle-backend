package com.triphuddle.api.group.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Request body for using an uploaded file as a group's picture.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class SetGroupPictureRequest {

    // The objectPath the upload URL came with.
    @NotBlank
    private String objectPath;
}
