package com.triphuddle.api.expense.dto;

import java.util.List;
import java.util.UUID;

/**
 * Who owes whom on a trip, per currency: there is no conversion between currencies.
 *
 * @param perCurrency one entry per currency used
 */
public record BalancesResponse(List<CurrencyBalances> perCurrency) {

    /**
     * The balances in one currency.
     *
     * @param currency its ISO 4217 code
     * @param total what the trip's expenses in it add up to
     * @param perUser each traveller's paid, owed and net
     * @param suggestedTransfers payments that would settle everyone, as few as the greedy rule finds
     */
    public record CurrencyBalances(String currency, long total, List<UserBalance> perUser,
                                   List<Transfer> suggestedTransfers) {
    }

    /**
     * One traveller's balance; net is positive when they are owed.
     *
     * @param userId the traveller
     * @param paid what they paid for expenses
     * @param owed their parts of expenses
     * @param net paid minus owed, plus settlements paid, minus settlements received
     */
    public record UserBalance(UUID userId, long paid, long owed, long net) {
    }

    /**
     * A payment that would settle up.
     *
     * @param fromUserId who pays
     * @param toUserId who is paid
     * @param amountMinor how much
     */
    public record Transfer(UUID fromUserId, UUID toUserId, long amountMinor) {
    }
}
