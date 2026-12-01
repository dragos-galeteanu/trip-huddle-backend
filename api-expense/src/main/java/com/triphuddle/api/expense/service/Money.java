package com.triphuddle.api.expense.service;

import java.math.BigDecimal;
import java.util.Currency;

/**
 * Amounts in minor units, written for people with their currency's own decimals.
 */
public final class Money {

    private Money() {
    }

    /**
     * Write an amount, such as "84.50 EUR" or "1200 JPY".
     *
     * @param amountMinor the amount in minor units
     * @param currency its ISO 4217 code
     * @return the amount and code
     */
    public static String format(long amountMinor, String currency) {
        int digits;
        try {
            digits = Math.max(0, Currency.getInstance(currency).getDefaultFractionDigits());
        } catch (IllegalArgumentException e) {
            // A code the JDK doesn't know: two decimals, as most currencies have.
            digits = 2;
        }
        return BigDecimal.valueOf(amountMinor, digits).toPlainString() + " " + currency;
    }
}
