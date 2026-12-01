package com.triphuddle.amqp.expense;

import com.triphuddle.amqp.destination.TripPlanChangedContract;
import com.triphuddle.amqp.destination.TripPlanDeletedContract;
import com.triphuddle.amqp.group.GroupDeletedContract;
import com.triphuddle.amqp.group.GroupDisabledContract;
import com.triphuddle.amqp.group.GroupMembershipCreatedContract;
import com.triphuddle.amqp.group.GroupMembershipDeletedContract;
import com.triphuddle.amqp.group.GroupMembershipDisabledContract;
import com.triphuddle.amqp.group.GroupMembershipUpdatedContract;
import com.triphuddle.amqp.platform.CurrencyCreatedContract;
import com.triphuddle.amqp.platform.CurrencyDeletedContract;
import com.triphuddle.amqp.platform.CurrencyDisabledContract;
import com.triphuddle.amqp.user.UserDeletedContract;

import java.util.List;

/**
 * Every queue the expense contracts define, and api-expense's queues on other services' exchanges, declared on the
 * broker by {@code RabbitMQConfig}.
 */
public class ExpenseQueues {
    public static final List<String> QUEUE_NAMES = List.of(
            ExpenseChangedContract.EXPENSE_CHANGED_CHAT_QUEUE_NAME,
            ExpenseChangedContract.EXPENSE_CHANGED_CHAT_DLQ_NAME,
            ExpenseReminderRequestedContract.EXPENSE_REMINDER_REQUESTED_QUEUE_NAME,
            ExpenseReminderRequestedContract.EXPENSE_REMINDER_REQUESTED_DLQ_NAME,
            TripPlanChangedContract.TRIP_PLAN_CHANGED_EXPENSE_QUEUE_NAME,
            TripPlanChangedContract.TRIP_PLAN_CHANGED_EXPENSE_DLQ_NAME,
            TripPlanDeletedContract.TRIP_PLAN_DELETED_EXPENSE_QUEUE_NAME,
            TripPlanDeletedContract.TRIP_PLAN_DELETED_EXPENSE_DLQ_NAME,
            GroupMembershipCreatedContract.GROUP_MEMBERSHIP_CREATED_EXPENSE_QUEUE_NAME,
            GroupMembershipCreatedContract.GROUP_MEMBERSHIP_CREATED_EXPENSE_DLQ_NAME,
            GroupMembershipUpdatedContract.GROUP_MEMBERSHIP_UPDATED_EXPENSE_QUEUE_NAME,
            GroupMembershipUpdatedContract.GROUP_MEMBERSHIP_UPDATED_EXPENSE_DLQ_NAME,
            GroupMembershipDisabledContract.GROUP_MEMBERSHIP_DISABLED_EXPENSE_QUEUE_NAME,
            GroupMembershipDisabledContract.GROUP_MEMBERSHIP_DISABLED_EXPENSE_DLQ_NAME,
            GroupMembershipDeletedContract.GROUP_MEMBERSHIP_DELETED_EXPENSE_QUEUE_NAME,
            GroupMembershipDeletedContract.GROUP_MEMBERSHIP_DELETED_EXPENSE_DLQ_NAME,
            GroupDisabledContract.GROUP_DISABLED_EXPENSE_QUEUE_NAME,
            GroupDisabledContract.GROUP_DISABLED_EXPENSE_DLQ_NAME,
            GroupDeletedContract.GROUP_DELETED_EXPENSE_QUEUE_NAME,
            GroupDeletedContract.GROUP_DELETED_EXPENSE_DLQ_NAME,
            UserDeletedContract.USER_DELETED_EXPENSE_QUEUE_NAME,
            UserDeletedContract.USER_DELETED_EXPENSE_DLQ_NAME,
            CurrencyCreatedContract.CURRENCY_CREATED_EXPENSE_QUEUE_NAME,
            CurrencyCreatedContract.CURRENCY_CREATED_EXPENSE_DLQ_NAME,
            CurrencyDisabledContract.CURRENCY_DISABLED_EXPENSE_QUEUE_NAME,
            CurrencyDisabledContract.CURRENCY_DISABLED_EXPENSE_DLQ_NAME,
            CurrencyDeletedContract.CURRENCY_DELETED_EXPENSE_QUEUE_NAME,
            CurrencyDeletedContract.CURRENCY_DELETED_EXPENSE_DLQ_NAME
    );
}
