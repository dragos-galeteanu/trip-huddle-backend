package com.triphuddle.api.group.controller;

import com.triphuddle.api.group.dto.CreateGroupPictureUploadRequest;
import com.triphuddle.api.group.dto.GroupResponse;
import com.triphuddle.api.group.dto.SetGroupPictureRequest;
import com.triphuddle.api.group.service.GroupPictureService;
import com.triphuddle.common.picture.PictureUploadUrl;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * REST endpoints for a group's picture under {@code /api/v1/groups}: upload straight to the bucket, then set.
 */
@RestController
@RequestMapping("/api/v1/groups")
@RequiredArgsConstructor
@Tag(name = "Group pictures")
public class GroupPictureController {

    private final GroupPictureService pictureService;

    /**
     * Get a signed URL to upload the group's picture to.
     *
     * @param id the group
     * @param request the file's type and size
     * @return where and how to upload it
     */
    @PostMapping("/{id}/picture/upload-url")
    @PreAuthorize("@GroupPolicy.canManagePicture(authentication, #id)")
    public ResponseEntity<PictureUploadUrl> uploadUrl(@PathVariable UUID id,
                                                      @Valid @RequestBody CreateGroupPictureUploadRequest request) {
        return ResponseEntity.ok(pictureService.createUploadUrl(id, request.getContentType(),
                request.getSizeBytes()));
    }

    /**
     * Use an uploaded file as the group's picture.
     *
     * @param id the group
     * @param request where it was uploaded
     * @return the group
     */
    @PutMapping("/{id}/picture")
    @PreAuthorize("@GroupPolicy.canManagePicture(authentication, #id)")
    public ResponseEntity<GroupResponse> set(@PathVariable UUID id, @Valid @RequestBody SetGroupPictureRequest request) {
        return ResponseEntity.ok(pictureService.set(id, request.getObjectPath()));
    }

    /**
     * Remove the group's picture.
     *
     * @param id the group
     * @return an empty response
     */
    @DeleteMapping("/{id}/picture")
    @PreAuthorize("@GroupPolicy.canRemovePicture(authentication, #id)")
    public ResponseEntity<Void> remove(@PathVariable UUID id) {
        pictureService.remove(id);
        return ResponseEntity.noContent().build();
    }
}
