package com.triphuddle.api.user.service;

import com.triphuddle.api.user.dto.UserProfileResponse;
import com.triphuddle.api.user.entity.PictureKind;
import com.triphuddle.api.user.entity.UserProfile;
import com.triphuddle.api.user.mapper.UserProfileMapper;
import com.triphuddle.api.user.repository.UserProfileRepository;
import com.triphuddle.common.picture.PictureProcessor;
import com.triphuddle.common.picture.PictureStorage;
import com.triphuddle.common.picture.PictureUploadUrl;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Profile and cover pictures uploaded to the bucket. An upload goes straight to the bucket through a signed URL;
 * setting it draws it again as JPEGs (which drops its EXIF, GPS location included) and deletes the original.
 */
@Slf4j
@Service
@Transactional
@RequiredArgsConstructor
public class UserPictureService {

    static final long MAX_PROFILE_BYTES = 5L * 1024 * 1024;
    static final long MAX_COVER_BYTES = 10L * 1024 * 1024;
    static final int SMALL_SIZE = 128;
    static final int LARGE_SIZE = 512;
    static final int COVER_SIZE = 1600;

    private final UserProfileRepository profileRepository;
    private final UserProfileMapper profileMapper;
    private final PictureStorage pictureStorage;
    private final ProfilePictureNotifier pictureNotifier;

    /**
     * Create a signed URL to upload one of the caller's pictures.
     *
     * @param userId the caller
     * @param kind which picture
     * @param contentType image/jpeg, image/png or image/webp
     * @param sizeBytes the file's size
     * @return where and how to upload it
     */
    @Transactional(readOnly = true)
    public PictureUploadUrl createUploadUrl(UUID userId, PictureKind kind, String contentType, long sizeBytes) {
        requireProfile(userId);
        return pictureStorage.createUploadUrl(uploadPrefix(userId, kind) + UUID.randomUUID(), contentType, sizeBytes,
                maxBytes(kind));
    }

    /**
     * Use an upload as one of the caller's pictures, replacing the one before.
     *
     * @param userId the caller
     * @param kind which picture
     * @param objectPath where it was uploaded
     * @return the profile
     */
    public UserProfileResponse set(UUID userId, PictureKind kind, String objectPath) {
        if (!objectPath.startsWith(uploadPrefix(userId, kind))) {
            throw new IllegalStateException("The picture was not uploaded by you for this");
        }
        UserProfile profile = requireProfile(userId);
        byte[] original = pictureStorage.readUploaded(objectPath, maxBytes(kind));
        List<String> previous = pathsOf(profile, kind);
        String base = "users/%s/%s/%s".formatted(userId, kind, UUID.randomUUID());
        try {
            if (kind == PictureKind.PROFILE) {
                List<byte[]> squares = PictureProcessor.squares(original, SMALL_SIZE, LARGE_SIZE);
                pictureStorage.storeJpeg(base + "-" + SMALL_SIZE + ".jpg", squares.get(0));
                pictureStorage.storeJpeg(base + "-" + LARGE_SIZE + ".jpg", squares.get(1));
                profile.setProfilePictureSmallPath(base + "-" + SMALL_SIZE + ".jpg");
                profile.setProfilePicturePath(base + "-" + LARGE_SIZE + ".jpg");
                profile.setProfilePictureUrl(null);
            } else {
                pictureStorage.storeJpeg(base + "-" + COVER_SIZE + ".jpg", PictureProcessor.fitted(original, COVER_SIZE));
                profile.setCoverPicturePath(base + "-" + COVER_SIZE + ".jpg");
                profile.setCoverPictureUrl(null);
            }
        } finally {
            // The original keeps its EXIF, so it never stays, whether or not it could be drawn.
            pictureStorage.deleteQuietly(List.of(objectPath));
        }
        UserProfile saved = profileRepository.saveAndFlush(profile);
        pictureStorage.deleteAfterCommit(previous);
        pictureNotifier.announce(saved, kind == PictureKind.PROFILE, kind == PictureKind.COVER);
        log.info("Picture set [userId={}, kind={}]", userId, kind);
        return withPictures(profileMapper.toResponse(saved), saved);
    }

    /**
     * Remove one of a user's pictures, uploaded or linked; removing one that isn't there changes nothing.
     *
     * @param userId the user
     * @param kind which picture
     */
    public void remove(UUID userId, PictureKind kind) {
        profileRepository.findByUserIdAndDeletedAtIsNull(userId).ifPresent(profile -> {
            List<String> paths = pathsOf(profile, kind);
            boolean isLinked = kind == PictureKind.PROFILE ? profile.getProfilePictureUrl() != null
                    : profile.getCoverPictureUrl() != null;
            if (paths.isEmpty() && !isLinked) {
                return;
            }
            clear(profile, kind);
            UserProfile saved = profileRepository.saveAndFlush(profile);
            pictureStorage.deleteAfterCommit(paths);
            pictureNotifier.announce(saved, kind == PictureKind.PROFILE, kind == PictureKind.COVER);
            log.info("Picture removed [userId={}, kind={}]", userId, kind);
        });
    }

    /**
     * Delete a deleted user's uploaded pictures from the bucket.
     *
     * @param userId the user
     */
    public void deleteForUser(UUID userId) {
        profileRepository.findByUserIdAndDeletedAtIsNull(userId).ifPresent(profile -> {
            List<String> paths = new ArrayList<>(pathsOf(profile, PictureKind.PROFILE));
            paths.addAll(pathsOf(profile, PictureKind.COVER));
            clear(profile, PictureKind.PROFILE);
            clear(profile, PictureKind.COVER);
            pictureStorage.deleteAfterCommit(paths);
        });
    }

    /**
     * Fill a profile's picture URLs: signed URLs for uploaded pictures, otherwise the linked URLs.
     *
     * @param response the profile as mapped
     * @param profile the profile
     * @return the profile with its pictures
     */
    @Transactional(readOnly = true)
    public UserProfileResponse withPictures(UserProfileResponse response, UserProfile profile) {
        Map<String, String> sizes = new LinkedHashMap<>();
        pictureStorage.downloadUrl(profile.getProfilePictureSmallPath())
                .ifPresent(url -> sizes.put(String.valueOf(SMALL_SIZE), url));
        pictureStorage.downloadUrl(profile.getProfilePicturePath())
                .ifPresent(url -> sizes.put(String.valueOf(LARGE_SIZE), url));
        String profilePictureUrl = profile.getProfilePicturePath() == null ? response.profilePictureUrl()
                : sizes.get(String.valueOf(LARGE_SIZE));
        String coverPictureUrl = profile.getCoverPicturePath() == null ? response.coverPictureUrl()
                : pictureStorage.downloadUrl(profile.getCoverPicturePath()).orElse(null);
        return new UserProfileResponse(response.id(), response.userId(), response.bio(), response.countryCode(),
                profilePictureUrl, coverPictureUrl, response.xUrl(), response.facebookUrl(), response.instagramUrl(),
                response.websiteUrl(), response.createdAt(), response.updatedAt(), response.disabledAt(),
                response.deletedAt(), sizes);
    }

    /**
     * The avatar to show for a user in lists: the small uploaded picture, otherwise the linked URL.
     *
     * @param smallPath the small uploaded picture, or null
     * @param linkedUrl the linked URL, or null
     * @return the URL, or null
     */
    public String avatarUrl(String smallPath, String linkedUrl) {
        return smallPath == null ? linkedUrl : pictureStorage.downloadUrl(smallPath).orElse(null);
    }

    private UserProfile requireProfile(UUID userId) {
        return profileRepository.findByUserIdAndDeletedAtIsNull(userId)
                .orElseThrow(() -> new IllegalStateException("Create your profile before adding pictures"));
    }

    private static void clear(UserProfile profile, PictureKind kind) {
        if (kind == PictureKind.PROFILE) {
            profile.setProfilePicturePath(null);
            profile.setProfilePictureSmallPath(null);
            profile.setProfilePictureUrl(null);
        } else {
            profile.setCoverPicturePath(null);
            profile.setCoverPictureUrl(null);
        }
    }

    private static List<String> pathsOf(UserProfile profile, PictureKind kind) {
        List<String> paths = new ArrayList<>();
        if (kind == PictureKind.PROFILE) {
            if (profile.getProfilePicturePath() != null) {
                paths.add(profile.getProfilePicturePath());
            }
            if (profile.getProfilePictureSmallPath() != null) {
                paths.add(profile.getProfilePictureSmallPath());
            }
        } else if (profile.getCoverPicturePath() != null) {
            paths.add(profile.getCoverPicturePath());
        }
        return paths;
    }

    private static long maxBytes(PictureKind kind) {
        return kind == PictureKind.PROFILE ? MAX_PROFILE_BYTES : MAX_COVER_BYTES;
    }

    // The caller's ID is in the path, so nobody can set someone else's upload as their picture.
    private static String uploadPrefix(UUID userId, PictureKind kind) {
        return "users/%s/%s/uploads/".formatted(userId, kind);
    }
}
