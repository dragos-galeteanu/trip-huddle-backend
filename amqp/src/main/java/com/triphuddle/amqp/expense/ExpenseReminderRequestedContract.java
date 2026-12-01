package com.triphuddle.amqp.expense;

/**
 * Names for {@link ExpenseReminderRequestedEvent}, which only api-user reads, to send the email.
 */
public class ExpenseReminderRequestedContract {
    public static final String EXPENSE_REMINDER_REQUESTED_QUEUE_NAME = "expense.reminder.requested.queue";
    public static final String EXPENSE_REMINDER_REQUESTED_DLQ_NAME = "expense.reminder.requested.dlq";
}
