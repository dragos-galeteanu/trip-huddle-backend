package com.triphuddle.api.expense.service;

import com.triphuddle.amqp.RabbitMQMessageProducer;
import com.triphuddle.amqp.expense.ExpenseChangeType;
import com.triphuddle.amqp.expense.ExpenseChangedContract;
import com.triphuddle.amqp.expense.ExpenseChangedEvent;
import com.triphuddle.amqp.expense.ExpenseReminderRequestedContract;
import com.triphuddle.amqp.expense.ExpenseReminderRequestedEvent;
import com.triphuddle.amqp.notification.NotificationPushContract;
import com.triphuddle.amqp.notification.SendPushRequest;
import com.triphuddle.api.expense.config.ExpenseProperties;
import com.triphuddle.api.expense.entity.ExpenseTripPlan;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Tells other services about expenses, once the transaction commits: every change for the travellers (through
 * api-chat), and reminders (an email through api-user, and a push).
 */
@Component
@RequiredArgsConstructor
public class ExpenseNotifier {

    private final RabbitMQMessageProducer messageProducer;
    private final TripAccess tripAccess;
    private final ExpenseProperties properties;
    private final Clock clock;

    /**
     * Tell the travellers an expense or settlement changed.
     *
     * @param plan the plan
     * @param type what changed
     * @param actorUserId who changed it
     * @param targetId the expense or settlement
     * @param title the expense's title, or null
     * @param amountMinor its amount
     * @param currency its currency
     */
    public void changed(ExpenseTripPlan plan, ExpenseChangeType type, UUID actorUserId, UUID targetId, String title,
                        long amountMinor, String currency) {
        messageProducer.publishAfterCommit(new ExpenseChangedEvent(UUID.randomUUID(), type, plan.getPlanId(),
                        plan.getGroupId(), actorUserId, tripAccess.travellers(plan), targetId, title, amountMinor,
                        currency, clock.instant().truncatedTo(ChronoUnit.MICROS)),
                ExpenseChangedContract.EXPENSE_CHANGED_EXCHANGE_NAME, "");
    }

    /**
     * Remind a debtor, by email and push.
     *
     * @param plan the plan
     * @param fromUserId the creditor
     * @param toUserId the debtor
     * @param amountMinor what is owed
     * @param currency its currency
     */
    public void reminder(ExpenseTripPlan plan, UUID fromUserId, UUID toUserId, long amountMinor, String currency) {
        String amount = Money.format(amountMinor, currency);
        messageProducer.publishAfterCommit(new ExpenseReminderRequestedEvent(plan.getPlanId(), plan.getTitle(),
                        fromUserId, toUserId, amountMinor, currency, amount), "",
                ExpenseReminderRequestedContract.EXPENSE_REMINDER_REQUESTED_QUEUE_NAME);
        messageProducer.publishAfterCommit(new SendPushRequest(List.of(toUserId), "Time to settle up",
                        "You owe %s on %s".formatted(amount, plan.getTitle() == null ? "a trip" : plan.getTitle()),
                        Map.of("type", "EXPENSE_REMINDER", "planId", plan.getPlanId().toString(),
                                "planUrl", properties.planUrl().replace("{planId}", plan.getPlanId().toString()))),
                "", NotificationPushContract.PUSH_QUEUE_NAME);
    }
}
