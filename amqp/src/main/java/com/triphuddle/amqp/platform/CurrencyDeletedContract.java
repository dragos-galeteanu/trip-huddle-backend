package com.triphuddle.amqp.platform;

/**
 * Names for {@link CurrencyDeletedEvent}. It is published once to a fanout exchange, and each consuming service
 * reads its own queue bound to it: the original queue, which nothing reads yet, and {@code EXPENSE_} api-expense's.
 */
public class CurrencyDeletedContract {
    public static final String CURRENCY_DELETED_QUEUE_NAME = "platform.currency.deleted.queue";
    public static final String CURRENCY_DELETED_DLQ_NAME = "platform.currency.deleted.dlq";
    public static final String CURRENCY_DELETED_EXCHANGE_NAME = "platform.currency.deleted.exchange";
    public static final String CURRENCY_DELETED_EXPENSE_QUEUE_NAME = "platform.currency.deleted.expense.queue";
    public static final String CURRENCY_DELETED_EXPENSE_DLQ_NAME = "platform.currency.deleted.expense.dlq";
}
