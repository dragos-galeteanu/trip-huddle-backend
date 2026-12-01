package com.triphuddle.api.user.messaging;

import com.triphuddle.amqp.RabbitMQMessageProducer;
import com.triphuddle.amqp.expense.ExpenseReminderRequestedContract;
import com.triphuddle.amqp.expense.ExpenseReminderRequestedEvent;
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

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Emails a traveller whom a fellow traveller reminded that they owe them money on a trip.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ExpenseReminderListener {

    private final UserRepository userRepository;
    private final RabbitMQMessageProducer messageProducer;
    private final NotificationSettingsService notificationSettings;

    @Value("${app.frontend-url}")
    private String frontendUrl;

    /**
     * Email the debtor, naming who is owed; only verified, active users get it.
     *
     * @param event the reminder
     */
    @RabbitListener(queues = ExpenseReminderRequestedContract.EXPENSE_REMINDER_REQUESTED_QUEUE_NAME,
            containerFactory = "simpleRabbitListenerContainerFactory")
    public void onReminderRequested(ExpenseReminderRequestedEvent event) {
        log.info("Received expense reminder [planId={}, toUserId={}]", event.planId(), event.toUserId());
        Optional<User> debtor = userRepository.findByIdAndDeletedAtIsNullAndDisabledAtIsNull(event.toUserId())
                .filter(User::isEmailVerified)
                .filter(found -> notificationSettings.isEmailEnabled(found.getId(), NotificationType.EXPENSE_REMINDER));
        if (debtor.isEmpty()) {
            log.info("No verified user to remind about an expense [userId={}]", event.toUserId());
            return;
        }
        Map<String, Object> data = new HashMap<>();
        data.put("firstName", debtor.get().getFirstName());
        userRepository.findByIdAndDeletedAtIsNullAndDisabledAtIsNull(event.fromUserId())
                .ifPresent(creditor -> data.put("creditorName", creditor.getFirstName()));
        data.put("planTitle", event.planTitle());
        data.put("amount", event.amount());
        data.put("expensesUrl", "%s/trips/%s/expenses".formatted(frontendUrl, event.planId()));
        messageProducer.publish(new SendEmailRequest(NotificationEmailType.EXPENSE_REMINDER,
                debtor.get().getEmail(), data), "", NotificationEmailContract.EMAIL_QUEUE_NAME);
    }
}
