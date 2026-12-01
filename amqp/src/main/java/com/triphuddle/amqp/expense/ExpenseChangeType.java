package com.triphuddle.amqp.expense;

/**
 * What changed in a trip's shared expenses, in an {@link ExpenseChangedEvent}.
 */
public enum ExpenseChangeType {
    EXPENSE_CREATED,
    EXPENSE_UPDATED,
    EXPENSE_DELETED,
    SETTLEMENT_RECORDED,
    SETTLEMENT_DELETED
}
