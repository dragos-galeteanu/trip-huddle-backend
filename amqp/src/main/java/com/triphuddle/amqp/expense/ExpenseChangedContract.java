package com.triphuddle.amqp.expense;

/**
 * Names for {@link ExpenseChangedEvent}. It is published once to a fanout exchange, and each consuming service reads
 * its own queue bound to it: {@code CHAT_} api-chat's, which tells sockets, pushes and keeps the activity feed.
 */
public class ExpenseChangedContract {
    public static final String EXPENSE_CHANGED_EXCHANGE_NAME = "expense.changed.exchange";
    public static final String EXPENSE_CHANGED_CHAT_QUEUE_NAME = "expense.changed.chat.queue";
    public static final String EXPENSE_CHANGED_CHAT_DLQ_NAME = "expense.changed.chat.dlq";
}
