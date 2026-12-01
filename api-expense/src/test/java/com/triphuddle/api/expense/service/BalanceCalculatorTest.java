package com.triphuddle.api.expense.service;

import com.triphuddle.api.expense.dto.BalancesResponse;
import com.triphuddle.api.expense.entity.Expense;
import com.triphuddle.api.expense.entity.ExpenseShare;
import com.triphuddle.api.expense.entity.Settlement;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * EXP-2: balances per currency, with no conversion, and the transfers that settle them.
 */
class BalanceCalculatorTest {

    private static final UUID ANA = new UUID(0, 1);
    private static final UUID BOB = new UUID(0, 2);
    private static final UUID CID = new UUID(0, 3);

    private static Expense expense(UUID paidBy, long amount, String currency, Map<UUID, Long> shares) {
        Expense expense = new Expense();
        expense.setPaidBy(paidBy);
        expense.setAmountMinor(amount);
        expense.setCurrency(currency);
        shares.forEach((userId, part) -> {
            ExpenseShare share = new ExpenseShare();
            share.setUserId(userId);
            share.setAmountMinor(part);
            expense.getShares().add(share);
        });
        return expense;
    }

    private static Settlement settlement(UUID from, UUID to, long amount, String currency) {
        Settlement settlement = new Settlement();
        settlement.setFromUserId(from);
        settlement.setToUserId(to);
        settlement.setAmountMinor(amount);
        settlement.setCurrency(currency);
        return settlement;
    }

    @Test
    void eachCurrencyBalancesOnItsOwnAndSettlementsCount() {
        BalancesResponse balances = BalanceCalculator.balances(List.of(
                expense(ANA, 9000, "EUR", Map.of(ANA, 3000L, BOB, 3000L, CID, 3000L)),
                expense(BOB, 3000, "RON", Map.of(ANA, 1500L, BOB, 1500L))),
                List.of(settlement(CID, ANA, 1000, "EUR")));

        assertThat(balances.perCurrency()).extracting(BalancesResponse.CurrencyBalances::currency)
                .containsExactly("EUR", "RON");
        BalancesResponse.CurrencyBalances eur = balances.perCurrency().get(0);
        assertThat(eur.total()).isEqualTo(9000);
        Map<UUID, Long> net = eur.perUser().stream()
                .collect(Collectors.toMap(BalancesResponse.UserBalance::userId, BalancesResponse.UserBalance::net));
        assertThat(net).containsEntry(ANA, 5000L).containsEntry(BOB, -3000L).containsEntry(CID, -2000L);
        assertThat(eur.suggestedTransfers()).containsExactly(new BalancesResponse.Transfer(BOB, ANA, 3000),
                new BalancesResponse.Transfer(CID, ANA, 2000));
        assertThat(BalanceCalculator.netOf(balances, "RON", ANA)).isEqualTo(-1500);
        assertThat(BalanceCalculator.netOf(balances, "USD", ANA)).isZero();
    }

    @Test
    void evenBalancesNeedNoTransfers() {
        BalancesResponse balances = BalanceCalculator.balances(List.of(
                expense(ANA, 100, "EUR", Map.of(ANA, 100L))), List.of());

        assertThat(balances.perCurrency().get(0).suggestedTransfers()).isEmpty();
    }

    @Test
    void moneyIsWrittenWithItsCurrencysDecimals() {
        assertThat(Money.format(8450, "EUR")).isEqualTo("84.50 EUR");
        assertThat(Money.format(1200, "JPY")).isEqualTo("1200 JPY");
        assertThat(Money.format(5, "XYZ")).isEqualTo("0.05 XYZ");
    }
}
