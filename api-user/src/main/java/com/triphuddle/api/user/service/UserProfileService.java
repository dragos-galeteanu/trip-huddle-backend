package com.triphuddle.api.user.service;

import com.triphuddle.common.dto.Paginated;
import com.triphuddle.common.exception.ResourceNotFoundException;
import com.triphuddle.common.filter.PaginationFilter;
import com.triphuddle.common.service.BaseJpaService;
import com.triphuddle.api.user.dto.CreateUserProfileRequest;
import com.triphuddle.api.user.dto.UpdateUserProfileRequest;
import com.triphuddle.api.user.dto.UserProfileResponse;
import com.triphuddle.api.user.entity.UserProfile;
import com.triphuddle.api.user.mapper.UserProfileMapper;
import com.triphuddle.api.user.repository.UserProfileRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Manages user profiles and publishes an event when a profile or cover picture changes.
 */
@Service
@RequiredArgsConstructor
@Transactional
@Slf4j
public class UserProfileService implements BaseJpaService<UserProfile, CreateUserProfileRequest, UpdateUserProfileRequest, UserProfileResponse> {

    private final UserProfileRepository userProfileRepository;
    private final UserProfileMapper userProfileMapper;
    private final UserService userService;
    private final ProfilePictureNotifier pictureNotifier;
    private final UserPictureService pictureService;

    @Override
    public UserProfileResponse create(CreateUserProfileRequest createUserProfileRequest) {
        UUID userId = createUserProfileRequest.getUserId();

        if (userProfileRepository.existsByUserId(userId)) {
            throw new IllegalStateException("UserProfile with userId=%s already exists".formatted(userId));
        }

        UserProfile userProfile = new UserProfile();
        userProfileMapper.createEntityFromRequest(userProfile, createUserProfileRequest);
        userProfile.setUser(userService.getEntityById(userId));

        UserProfile saved = userProfileRepository.saveAndFlush(userProfile);
        log.info("UserProfile created [id={}]", saved.getId());
        return toResponse(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public UserProfile getEntityById(UUID id) {
        return userProfileRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new ResourceNotFoundException("UserProfile with id=%s not found".formatted(id)));
    }

    @Override
    @Transactional(readOnly = true)
    public UserProfileResponse getById(UUID id) {
        return toResponse(getEntityById(id));
    }

    @Override
    @Transactional(readOnly = true)
    public Paginated<UserProfileResponse> getAll(PaginationFilter filter) {
        Page<UserProfile> userProfilePage = userProfileRepository.findAllByDeletedAtIsNull(filter.toPageable());
        return Paginated.of(userProfilePage, profiles -> profiles.stream().map(this::toResponse).toList());
    }

    @Override
    public UserProfileResponse update(UpdateUserProfileRequest updateUserProfileRequest) {
        UserProfile userProfile = this.getEntityById(updateUserProfileRequest.getId());

        if (!userProfile.getUser().getId().equals(updateUserProfileRequest.getUserId())) {
            throw new ResourceNotFoundException("UserProfile with id=%s and userId=%s not found"
                    .formatted(updateUserProfileRequest.getId(), updateUserProfileRequest.getUserId()));
        }

        String previousProfilePictureUrl = userProfile.getProfilePictureUrl();
        String previousCoverPictureUrl = userProfile.getCoverPictureUrl();

        userProfileMapper.updateEntityFromRequest(userProfile, updateUserProfileRequest);

        UserProfile saved = userProfileRepository.saveAndFlush(userProfile);
        log.info("UserProfile updated [id={}]", saved.getId());

        publishPictureUpdatedIfChanged(saved, previousProfilePictureUrl, previousCoverPictureUrl);
        return toResponse(saved);
    }

    /**
     * Announce a picture change if either picture URL changed, and nothing otherwise.
     *
     * @param userProfile the saved profile
     * @param previousProfilePictureUrl the profile picture URL as it was before the update
     * @param previousCoverPictureUrl the cover picture URL as it was before the update
     */
    private void publishPictureUpdatedIfChanged(UserProfile userProfile,
                                                String previousProfilePictureUrl,
                                                String previousCoverPictureUrl) {

        boolean profilePictureChanged = !Objects.equals(previousProfilePictureUrl, userProfile.getProfilePictureUrl());
        boolean coverPictureChanged = !Objects.equals(previousCoverPictureUrl, userProfile.getCoverPictureUrl());
        if (profilePictureChanged || coverPictureChanged) {
            pictureNotifier.announce(userProfile, profilePictureChanged, coverPictureChanged);
        }
    }

    @Override
    public UserProfileResponse disable(UUID id) {
        UserProfile userProfile = getEntityById(id);
        userProfile.setDisabledAt(Instant.now());

        UserProfile saved = userProfileRepository.saveAndFlush(userProfile);
        log.info("UserProfile disabled [id={}]", saved.getId());
        return toResponse(saved);
    }

    @Override
    public UserProfileResponse delete(UUID id) {
        UserProfile userProfile = getEntityById(id);
        userProfile.setDeletedAt(Instant.now());

        UserProfile saved = userProfileRepository.saveAndFlush(userProfile);
        log.info("UserProfile deleted [id={}]", saved.getId());
        return toResponse(saved);
    }

    // Uploaded pictures are served from the bucket, through signed URLs.
    private UserProfileResponse toResponse(UserProfile userProfile) {
        return pictureService.withPictures(userProfileMapper.toResponse(userProfile), userProfile);
    }
}
