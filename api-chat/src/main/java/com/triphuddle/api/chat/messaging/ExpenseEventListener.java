package com.triphuddle.api.chat.messaging;

import com.triphuddle.amqp.expense.ExpenseChangeType;
import com.triphuddle.amqp.expense.ExpenseChangedContract;
import com.triphuddle.amqp.expense.ExpenseChangedEvent;
import com.triphuddle.api.chat.dto.ChatEventType;
import com.triphuddle.api.chat.service.ActivityService;
import com.triphuddle.api.chat.service.ChatEventPublisher;
import com.triphuddle.api.chat.service.PushNotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

/**
 * Passes api-expense's changes on to a trip's travellers: live, by push for new expenses, and into the feed.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ExpenseEventListener {

    private final ChatEventPublisher eventPublisher;
    private final PushNotificationService pushService;
    private final ActivityService activityService;

    /**
     * Tell the travellers of a change to their trip's expenses.
     *
     * @param event the change
     */
    @RabbitListener(queues = ExpenseChangedContract.EXPENSE_CHANGED_CHAT_QUEUE_NAME,
            containerFactory = "simpleRabbitListenerContainerFactory")
    public void onChanged(ExpenseChangedEvent event) {
        log.info("Received expense changed [planId={}, type={}]", event.planId(), event.type());
        eventPublisher.publish(event.travellerUserIds(), ChatEventType.EXPENSES_UPDATED, null, event);
        if (event.type() == ExpenseChangeType.EXPENSE_CREATED) {
            // Pushed from here, so muting the group's chat silences its trip's expenses too.
            pushService.notifyNewExpense(event);
        }
        activityService.onExpenseChanged(event);
    }
}
