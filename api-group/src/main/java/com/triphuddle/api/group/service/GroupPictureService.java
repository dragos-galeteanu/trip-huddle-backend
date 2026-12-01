package com.triphuddle.api.group.service;

import com.triphuddle.amqp.RabbitMQMessageProducer;
import com.triphuddle.amqp.group.GroupUpdatedContract;
import com.triphuddle.amqp.group.GroupUpdatedEvent;
import com.triphuddle.api.group.dto.GroupResponse;
import com.triphuddle.api.group.entity.Group;
import com.triphuddle.api.group.mapper.GroupMapper;
import com.triphuddle.api.group.repository.GroupRepository;
import com.triphuddle.common.exception.ResourceNotFoundException;
import com.triphuddle.common.picture.PictureProcessor;
import com.triphuddle.common.picture.PictureStorage;
import com.triphuddle.common.picture.PictureUploadUrl;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A group's picture, uploaded to the bucket by its admins and drawn again as two square JPEGs, which drops the
 * original's EXIF, GPS location included.
 */
@Slf4j
@Service
@Transactional
@RequiredArgsConstructor
public class GroupPictureService {

    static final long MAX_BYTES = 5L * 1024 * 1024;
    static final int SMALL_SIZE = 128;
    static final int LARGE_SIZE = 512;

    private final GroupRepository groupRepository;
    private final GroupMapper groupMapper;
    private final PictureStorage pictureStorage;
    private final RabbitMQMessageProducer messageProducer;

    /**
     * Create a signed URL to upload a group's picture.
     *
     * @param groupId the group
     * @param contentType image/jpeg, image/png or image/webp
     * @param sizeBytes the file's size
     * @return where and how to upload it
     */
    @Transactional(readOnly = true)
    public PictureUploadUrl createUploadUrl(UUID groupId, String contentType, long sizeBytes) {
        requireGroup(groupId);
        return pictureStorage.createUploadUrl(uploadPrefix(groupId) + UUID.randomUUID(), contentType, sizeBytes,
                MAX_BYTES);
    }

    /**
     * Use an upload as the group's picture, replacing the one before.
     *
     * @param groupId the group
     * @param objectPath where it was uploaded
     * @return the group
     */
    public GroupResponse set(UUID groupId, String objectPath) {
        if (!objectPath.startsWith(uploadPrefix(groupId))) {
            throw new IllegalStateException("The picture was not uploaded for this group");
        }
        Group group = requireGroup(groupId);
        byte[] original = pictureStorage.readUploaded(objectPath, MAX_BYTES);
        List<String> previous = Arrays.asList(group.getPicturePath(), group.getPictureSmallPath());
        String base = "groups/%s/%s".formatted(groupId, UUID.randomUUID());
        try {
            List<byte[]> squares = PictureProcessor.squares(original, SMALL_SIZE, LARGE_SIZE);
            pictureStorage.storeJpeg(base + "-" + SMALL_SIZE + ".jpg", squares.get(0));
            pictureStorage.storeJpeg(base + "-" + LARGE_SIZE + ".jpg", squares.get(1));
        } finally {
            // The original keeps its EXIF, so it never stays, whether or not it could be drawn.
            pictureStorage.deleteQuietly(List.of(objectPath));
        }
        group.setPictureSmallPath(base + "-" + SMALL_SIZE + ".jpg");
        group.setPicturePath(base + "-" + LARGE_SIZE + ".jpg");
        Group saved = groupRepository.saveAndFlush(group);
        pictureStorage.deleteAfterCommit(previous);
        announce(saved);
        log.info("Group picture set [groupId={}]", groupId);
        return withPicture(groupMapper.toResponse(saved), saved);
    }

    /**
     * Remove a group's picture; removing one that isn't there changes nothing.
     *
     * @param groupId the group
     */
    public void remove(UUID groupId) {
        Group group = requireGroup(groupId);
        if (group.getPicturePath() == null && group.getPictureSmallPath() == null) {
            return;
        }
        List<String> paths = Arrays.asList(group.getPicturePath(), group.getPictureSmallPath());
        group.setPicturePath(null);
        group.setPictureSmallPath(null);
        Group saved = groupRepository.saveAndFlush(group);
        pictureStorage.deleteAfterCommit(paths);
        announce(saved);
        log.info("Group picture removed [groupId={}]", groupId);
    }

    /**
     * Delete a deleted group's picture from the bucket.
     *
     * @param group the group
     */
    public void deleteForGroup(Group group) {
        pictureStorage.deleteAfterCommit(Arrays.asList(group.getPicturePath(), group.getPictureSmallPath()));
        group.setPicturePath(null);
        group.setPictureSmallPath(null);
    }

    /**
     * Fill a group's picture with signed URLs.
     *
     * @param response the group as mapped
     * @param group the group
     * @return the group with its picture
     */
    public GroupResponse withPicture(GroupResponse response, Group group) {
        Map<String, String> sizes = new LinkedHashMap<>();
        pictureStorage.downloadUrl(group.getPictureSmallPath())
                .ifPresent(url -> sizes.put(String.valueOf(SMALL_SIZE), url));
        pictureStorage.downloadUrl(group.getPicturePath()).ifPresent(url -> sizes.put(String.valueOf(LARGE_SIZE), url));
        return new GroupResponse(response.id(), response.name(), response.description(), response.createdByUserId(),
                response.createdAt(), response.updatedAt(), response.disabledAt(), response.deletedAt(),
                sizes.get(String.valueOf(LARGE_SIZE)), sizes);
    }

    // The group's chat hears of it as of any change to the group, and tells its members to refresh.
    private void announce(Group group) {
        messageProducer.publishAfterCommit(new GroupUpdatedEvent(group.getId(), group.getName()), "",
                GroupUpdatedContract.GROUP_UPDATED_QUEUE_NAME);
    }

    private Group requireGroup(UUID groupId) {
        return groupRepository.findByIdAndDeletedAtIsNull(groupId)
                .orElseThrow(() -> new ResourceNotFoundException("Group with id=%s not found".formatted(groupId)));
    }

    private static String uploadPrefix(UUID groupId) {
        return "groups/%s/uploads/".formatted(groupId);
    }
}
