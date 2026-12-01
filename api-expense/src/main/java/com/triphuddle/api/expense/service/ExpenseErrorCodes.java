package com.triphuddle.api.expense.service;

/**
 * The codes this service's refusals carry in the error body's {@code code}, for clients to branch on.
 */
public final class ExpenseErrorCodes {

    // the trip was deleted or its group closed, so its expenses can't change.
    public static final String PLAN_READ_ONLY = "PLAN_READ_ONLY";

    // the currency is unknown, disabled or deleted.
    public static final String CURRENCY_NOT_ACTIVE = "CURRENCY_NOT_ACTIVE";

    // the payer or someone with a part does not travel on the trip.
    public static final String NOT_A_TRAVELLER = "NOT_A_TRAVELLER";

    // the settlement is more than its payer owes or its payee is owed.
    public static final String SETTLEMENT_TOO_LARGE = "SETTLEMENT_TOO_LARGE";

    // the reminded traveller doesn't owe the caller anything.
    public static final String NOTHING_OWED = "NOTHING_OWED";

    // the caller reminded them about this trip in the last 24 hours (429).
    public static final String REMINDER_TOO_SOON = "REMINDER_TOO_SOON";

    private ExpenseErrorCodes() {
    }
}
