package com.triphuddle.api.user.dto;

import com.triphuddle.api.user.entity.PictureKind;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Request body for an upload URL for one of the caller's pictures.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class CreatePictureUploadRequest {

    @NotNull
    private PictureKind kind;

    // image/jpeg, image/png or image/webp.
    @NotBlank
    private String contentType;

    @NotNull
    @Positive
    private Long sizeBytes;
}
