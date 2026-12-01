package com.triphuddle.amqp.platform;

/**
 * Names for {@link CurrencyCreatedEvent}. It is published once to a fanout exchange, and each consuming service
 * reads its own queue bound to it: the original queue, which nothing reads yet, and {@code EXPENSE_} api-expense's.
 */
public class CurrencyCreatedContract {
    public static final String CURRENCY_CREATED_QUEUE_NAME = "platform.currency.created.queue";
    public static final String CURRENCY_CREATED_DLQ_NAME = "platform.currency.created.dlq";
    public static final String CURRENCY_CREATED_EXCHANGE_NAME = "platform.currency.created.exchange";
    public static final String CURRENCY_CREATED_EXPENSE_QUEUE_NAME = "platform.currency.created.expense.queue";
    public static final String CURRENCY_CREATED_EXPENSE_DLQ_NAME = "platform.currency.created.expense.dlq";
}
