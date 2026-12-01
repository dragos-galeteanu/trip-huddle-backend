package com.triphuddle.api.user.messaging;

import com.triphuddle.amqp.RabbitMQMessageProducer;
import com.triphuddle.amqp.destination.TravelDocumentsReminderRequestedContract;
import com.triphuddle.amqp.destination.TravelDocumentsReminderRequestedEvent;
import com.triphuddle.amqp.notification.NotificationEmailContract;
import com.triphuddle.amqp.notification.NotificationEmailType;
import com.triphuddle.amqp.notification.NotificationType;
import com.triphuddle.amqp.notification.SendEmailRequest;
import com.triphuddle.api.user.entity.User;
import com.triphuddle.api.user.repository.UserRepository;
import com.triphuddle.api.user.service.NotificationSettingsService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Emails a traveller whose group admin reminded them to enter their travel documents.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class TravelDocumentsReminderListener {

    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH);

    private final UserRepository userRepository;
    private final RabbitMQMessageProducer messageProducer;
    private final NotificationSettingsService notificationSettings;

    @Value("${app.frontend-url}")
    private String frontendUrl;

    /**
     * Email the traveller a link to their travel documents; only verified, active users get it.
     *
     * @param event the reminder
     */
    @RabbitListener(queues = TravelDocumentsReminderRequestedContract.TRAVEL_DOCUMENTS_REMINDER_REQUESTED_QUEUE_NAME,
            containerFactory = "simpleRabbitListenerContainerFactory")
    public void onReminderRequested(TravelDocumentsReminderRequestedEvent event) {
        log.info("Received travel documents reminder [planId={}, userId={}]", event.planId(), event.userId());
        Optional<User> user = userRepository.findByIdAndDeletedAtIsNullAndDisabledAtIsNull(event.userId())
                .filter(User::isEmailVerified)
                .filter(found -> notificationSettings.isEmailEnabled(found.getId(), NotificationType.TRAVEL_DOCUMENTS_REMINDER));
        if (user.isEmpty()) {
            log.info("No verified user to remind about travel documents [userId={}]", event.userId());
            return;
        }

        Map<String, Object> data = new HashMap<>();
        data.put("firstName", user.get().getFirstName());
        data.put("planTitle", event.planTitle());
        data.put("startDate", DATE_FORMAT.format(event.startDate()));
        data.put("documentsUrl", frontendUrl + "/account/travel-documents");
        data.put("planUrl", event.planUrl());
        messageProducer.publish(new SendEmailRequest(NotificationEmailType.TRAVEL_DOCUMENTS_REMINDER,
                user.get().getEmail(), data), "", NotificationEmailContract.EMAIL_QUEUE_NAME);
        log.info("Event published for travel documents reminder email [planId={}, userId={}]", event.planId(),
                event.userId());
    }
}
