package com.triphuddle.api.user.controller;

import com.triphuddle.api.user.dto.CreatePictureUploadRequest;
import com.triphuddle.api.user.dto.SetPictureRequest;
import com.triphuddle.api.user.dto.UserProfileResponse;
import com.triphuddle.api.user.entity.PictureKind;
import com.triphuddle.api.user.service.UserPictureService;
import com.triphuddle.common.picture.PictureUploadUrl;
import com.triphuddle.common.security.SecurityUtils;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * REST endpoints for profile and cover pictures under {@code /api/v1/users}: upload straight to the bucket, then set.
 */
@RestController
@RequestMapping("/api/v1/users")
@RequiredArgsConstructor
@Tag(name = "User pictures")
public class UserPictureController {

    private final UserPictureService pictureService;

    /**
     * Get a signed URL to upload one of the caller's pictures to.
     *
     * @param request which picture, and the file's type and size
     * @param authentication the caller
     * @return where and how to upload it
     */
    @PostMapping("/me/pictures/upload-url")
    @PreAuthorize("@UserPolicy.canManageOwnPictures(authentication)")
    public ResponseEntity<PictureUploadUrl> uploadUrl(@Valid @RequestBody CreatePictureUploadRequest request,
                                                      Authentication authentication) {
        return ResponseEntity.ok(pictureService.createUploadUrl(SecurityUtils.extractUserId(authentication),
                request.getKind(), request.getContentType(), request.getSizeBytes()));
    }

    /**
     * Use an uploaded file as one of the caller's pictures.
     *
     * @param request which picture, and where it was uploaded
     * @param authentication the caller
     * @return the profile
     */
    @PutMapping("/me/pictures")
    @PreAuthorize("@UserPolicy.canManageOwnPictures(authentication)")
    public ResponseEntity<UserProfileResponse> set(@Valid @RequestBody SetPictureRequest request,
                                                   Authentication authentication) {
        return ResponseEntity.ok(pictureService.set(SecurityUtils.extractUserId(authentication), request.getKind(),
                request.getObjectPath()));
    }

    /**
     * Remove one of the caller's pictures.
     *
     * @param kind which picture
     * @param authentication the caller
     * @return an empty response
     */
    @DeleteMapping("/me/pictures/{kind}")
    @PreAuthorize("@UserPolicy.canManageOwnPictures(authentication)")
    public ResponseEntity<Void> removeMine(@PathVariable PictureKind kind, Authentication authentication) {
        pictureService.remove(SecurityUtils.extractUserId(authentication), kind);
        return ResponseEntity.noContent().build();
    }

    /**
     * Remove one of a user's pictures, for moderation.
     *
     * @param id the user
     * @param kind which picture
     * @return an empty response
     */
    @DeleteMapping("/{id}/pictures/{kind}")
    @PreAuthorize("@UserPolicy.canModeratePictures(authentication)")
    public ResponseEntity<Void> remove(@PathVariable UUID id, @PathVariable PictureKind kind) {
        pictureService.remove(id, kind);
        return ResponseEntity.noContent().build();
    }
}
