package com.triphuddle.api.user.service;

import com.triphuddle.amqp.RabbitMQMessageProducer;
import com.triphuddle.amqp.notification.NotificationEmailContract;
import com.triphuddle.amqp.notification.NotificationEmailType;
import com.triphuddle.amqp.notification.SendEmailRequest;
import com.triphuddle.amqp.user.UserProfilePictureUpdatedContract;
import com.triphuddle.amqp.user.UserProfilePictureUpdatedEvent;
import com.triphuddle.api.user.entity.User;
import com.triphuddle.api.user.entity.UserProfile;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Announces a changed profile or cover picture, once the transaction commits: the event, and the email to the user.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ProfilePictureNotifier {

    private final RabbitMQMessageProducer messageProducer;

    /**
     * Publish the picture-updated event and its notification email.
     *
     * @param userProfile the saved profile
     * @param profilePictureChanged whether the profile picture changed
     * @param coverPictureChanged whether the cover picture changed
     */
    public void announce(UserProfile userProfile, boolean profilePictureChanged, boolean coverPictureChanged) {
        messageProducer.publishAfterCommit(
                new UserProfilePictureUpdatedEvent(
                        userProfile.getUser().getId(),
                        userProfile.getId(),
                        userProfile.getProfilePictureUrl(),
                        userProfile.getCoverPictureUrl(),
                        profilePictureChanged,
                        coverPictureChanged
                ),
                "",
                UserProfilePictureUpdatedContract.USER_PROFILE_PICTURE_UPDATED_QUEUE_NAME
        );
        log.info("Event to publish after commit for user profile picture update "
                        + "[userProfileId={}, profilePictureChanged={}, coverPictureChanged={}]",
                userProfile.getId(), profilePictureChanged, coverPictureChanged);

        User user = userProfile.getUser();
        messageProducer.publishAfterCommit(
                new SendEmailRequest(
                        NotificationEmailType.PROFILE_PICTURE_UPDATED,
                        user.getEmail(),
                        Map.of(
                                "firstName", user.getFirstName(),
                                "profilePictureChanged", profilePictureChanged,
                                "coverPictureChanged", coverPictureChanged
                        )
                ),
                "",
                NotificationEmailContract.EMAIL_QUEUE_NAME
        );
        log.info("Event to publish after commit for user profile picture updated email [userProfileId={}]",
                userProfile.getId());
    }
}
