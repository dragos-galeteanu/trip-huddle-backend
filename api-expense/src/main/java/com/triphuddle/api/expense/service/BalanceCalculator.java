package com.triphuddle.api.expense.service;

import com.triphuddle.api.expense.dto.BalancesResponse;
import com.triphuddle.api.expense.entity.Expense;
import com.triphuddle.api.expense.entity.ExpenseShare;
import com.triphuddle.api.expense.entity.Settlement;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Works out who owes whom on a trip, in each currency on its own: net = paid − owed + settlements paid − settlements
 * received. Nothing is stored; balances follow the expenses and settlements as they are.
 */
public final class BalanceCalculator {

    private BalanceCalculator() {
    }

    /**
     * Work out the balances.
     *
     * @param expenses the trip's live expenses, with their shares
     * @param settlements the trip's live settlements
     * @return one entry per currency, in code order
     */
    public static BalancesResponse balances(List<Expense> expenses, List<Settlement> settlements) {
        Map<String, Ledger> ledgers = new TreeMap<>();
        for (Expense expense : expenses) {
            Ledger ledger = ledgers.computeIfAbsent(expense.getCurrency(), currency -> new Ledger());
            ledger.total += expense.getAmountMinor();
            ledger.of(expense.getPaidBy()).paid += expense.getAmountMinor();
            for (ExpenseShare share : expense.getShares()) {
                ledger.of(share.getUserId()).owed += share.getAmountMinor();
            }
        }
        for (Settlement settlement : settlements) {
            Ledger ledger = ledgers.computeIfAbsent(settlement.getCurrency(), currency -> new Ledger());
            ledger.of(settlement.getFromUserId()).settled += settlement.getAmountMinor();
            ledger.of(settlement.getToUserId()).settled -= settlement.getAmountMinor();
        }
        List<BalancesResponse.CurrencyBalances> perCurrency = new ArrayList<>();
        ledgers.forEach((currency, ledger) -> {
            List<BalancesResponse.UserBalance> users = ledger.users.entrySet().stream()
                    .map(entry -> new BalancesResponse.UserBalance(entry.getKey(), entry.getValue().paid,
                            entry.getValue().owed, entry.getValue().net()))
                    .toList();
            perCurrency.add(new BalancesResponse.CurrencyBalances(currency, ledger.total, users, transfers(users)));
        });
        return new BalancesResponse(perCurrency);
    }

    /**
     * A traveller's net in one currency of the balances.
     *
     * @param balances the balances
     * @param currency the currency
     * @param userId the traveller
     * @return their net, 0 if they have none
     */
    public static long netOf(BalancesResponse balances, String currency, UUID userId) {
        return balances.perCurrency().stream().filter(entry -> entry.currency().equals(currency))
                .flatMap(entry -> entry.perUser().stream()).filter(user -> user.userId().equals(userId))
                .mapToLong(BalancesResponse.UserBalance::net).findFirst().orElse(0);
    }

    // The largest debtor pays the largest creditor as much as both allow, until everyone is even.
    private static List<BalancesResponse.Transfer> transfers(List<BalancesResponse.UserBalance> users) {
        Comparator<long[]> largestFirst = (a, b) -> a[0] != b[0] ? Long.compare(b[0], a[0]) : 0;
        List<Map.Entry<UUID, long[]>> debtors = new ArrayList<>();
        List<Map.Entry<UUID, long[]>> creditors = new ArrayList<>();
        for (BalancesResponse.UserBalance user : users) {
            if (user.net() < 0) {
                debtors.add(Map.entry(user.userId(), new long[] {-user.net()}));
            } else if (user.net() > 0) {
                creditors.add(Map.entry(user.userId(), new long[] {user.net()}));
            }
        }
        List<BalancesResponse.Transfer> transfers = new ArrayList<>();
        while (!debtors.isEmpty() && !creditors.isEmpty()) {
            debtors.sort(Map.Entry.comparingByValue(largestFirst));
            creditors.sort(Map.Entry.comparingByValue(largestFirst));
            Map.Entry<UUID, long[]> debtor = debtors.get(0);
            Map.Entry<UUID, long[]> creditor = creditors.get(0);
            long amount = Math.min(debtor.getValue()[0], creditor.getValue()[0]);
            transfers.add(new BalancesResponse.Transfer(debtor.getKey(), creditor.getKey(), amount));
            debtor.getValue()[0] -= amount;
            creditor.getValue()[0] -= amount;
            if (debtor.getValue()[0] == 0) {
                debtors.remove(0);
            }
            if (creditor.getValue()[0] == 0) {
                creditors.remove(0);
            }
        }
        return transfers;
    }

    private static final class Ledger {
        private long total;
        private final Map<UUID, Account> users = new TreeMap<>();

        private Account of(UUID userId) {
            return users.computeIfAbsent(userId, id -> new Account());
        }
    }

    private static final class Account {
        private long paid;
        private long owed;
        // Settlements paid, minus settlements received.
        private long settled;

        private long net() {
            return paid - owed + settled;
        }
    }
}
