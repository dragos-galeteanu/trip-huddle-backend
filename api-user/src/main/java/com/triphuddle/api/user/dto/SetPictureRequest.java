package com.triphuddle.api.user.dto;

import com.triphuddle.api.user.entity.PictureKind;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Request body for using an uploaded file as one of the caller's pictures.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class SetPictureRequest {

    @NotNull
    private PictureKind kind;

    // The objectPath the upload URL came with.
    @NotBlank
    private String objectPath;
}
