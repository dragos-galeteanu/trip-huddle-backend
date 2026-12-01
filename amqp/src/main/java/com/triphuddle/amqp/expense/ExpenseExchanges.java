package com.triphuddle.amqp.expense;

import java.util.List;
import java.util.Map;

/**
 * Every expense exchange and the queues bound to it, one per consuming service.
 * {@code RabbitMQConfig} declares each as a durable fanout exchange with these queues bound to it.
 */
public class ExpenseExchanges {
    public static final Map<String, List<String>> BINDINGS = Map.of(
            ExpenseChangedContract.EXPENSE_CHANGED_EXCHANGE_NAME, List.of(
                    ExpenseChangedContract.EXPENSE_CHANGED_CHAT_QUEUE_NAME)
    );
}
