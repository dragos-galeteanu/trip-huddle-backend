package com.triphuddle.amqp.expense;

import java.util.UUID;

/**
 * Published when a traveller reminds another that they owe them money on a trip.
 *
 * @param planId the trip plan
 * @param planTitle its title
 * @param fromUserId who is owed, and reminds
 * @param toUserId who owes
 * @param amountMinor what is owed, in the currency's minor units
 * @param currency its ISO 4217 code
 * @param amount the same, written for people, such as "84.50 EUR"
 */
public record ExpenseReminderRequestedEvent(
        UUID planId,
        String planTitle,
        UUID fromUserId,
        UUID toUserId,
        long amountMinor,
        String currency,
        String amount
) {
}
