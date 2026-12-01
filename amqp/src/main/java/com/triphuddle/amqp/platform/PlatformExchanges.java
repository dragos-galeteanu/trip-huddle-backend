package com.triphuddle.amqp.platform;

import java.util.List;
import java.util.Map;

/**
 * Every platform exchange and the queues bound to it, one per consuming service.
 * {@code RabbitMQConfig} declares each as a durable fanout exchange with these queues bound to it.
 */
public class PlatformExchanges {
    public static final Map<String, List<String>> BINDINGS = Map.of(
            CurrencyCreatedContract.CURRENCY_CREATED_EXCHANGE_NAME, List.of(
                    CurrencyCreatedContract.CURRENCY_CREATED_QUEUE_NAME,
                    CurrencyCreatedContract.CURRENCY_CREATED_EXPENSE_QUEUE_NAME),
            CurrencyDisabledContract.CURRENCY_DISABLED_EXCHANGE_NAME, List.of(
                    CurrencyDisabledContract.CURRENCY_DISABLED_QUEUE_NAME,
                    CurrencyDisabledContract.CURRENCY_DISABLED_EXPENSE_QUEUE_NAME),
            CurrencyDeletedContract.CURRENCY_DELETED_EXCHANGE_NAME, List.of(
                    CurrencyDeletedContract.CURRENCY_DELETED_QUEUE_NAME,
                    CurrencyDeletedContract.CURRENCY_DELETED_EXPENSE_QUEUE_NAME)
    );
}
