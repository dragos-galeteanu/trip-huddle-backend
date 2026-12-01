package com.triphuddle.amqp.platform;

/**
 * Names for {@link CurrencyDisabledEvent}. It is published once to a fanout exchange, and each consuming service
 * reads its own queue bound to it: the original queue, which nothing reads yet, and {@code EXPENSE_} api-expense's.
 */
public class CurrencyDisabledContract {
    public static final String CURRENCY_DISABLED_QUEUE_NAME = "platform.currency.disabled.queue";
    public static final String CURRENCY_DISABLED_DLQ_NAME = "platform.currency.disabled.dlq";
    public static final String CURRENCY_DISABLED_EXCHANGE_NAME = "platform.currency.disabled.exchange";
    public static final String CURRENCY_DISABLED_EXPENSE_QUEUE_NAME = "platform.currency.disabled.expense.queue";
    public static final String CURRENCY_DISABLED_EXPENSE_DLQ_NAME = "platform.currency.disabled.expense.dlq";
}
