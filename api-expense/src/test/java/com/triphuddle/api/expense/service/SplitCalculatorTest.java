package com.triphuddle.api.expense.service;

import com.triphuddle.api.expense.entity.SplitType;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * EXP-1: parts always add up to the amount exactly, and rounding never depends on the order travellers are given.
 */
class SplitCalculatorTest {

    private static final UUID A = new UUID(0, 1);
    private static final UUID B = new UUID(0, 2);
    private static final UUID C = new UUID(0, 3);

    private static List<Long> amounts(List<SplitCalculator.Part> parts) {
        return parts.stream().map(SplitCalculator.Part::amountMinor).toList();
    }

    @Test
    void anEqualSplitGivesTheUnitsLeftToTheLowestUserIds() {
        List<SplitCalculator.Part> parts = SplitCalculator.split(SplitType.EQUAL, 100, List.of(
                new SplitCalculator.Input(C, null, null), new SplitCalculator.Input(A, 999L, 7),
                new SplitCalculator.Input(B, null, null)));

        assertThat(parts).extracting(SplitCalculator.Part::userId).containsExactly(A, B, C);
        assertThat(amounts(parts)).containsExactly(34L, 33L, 33L);
        assertThat(parts).allSatisfy(part -> assertThat(part.weight()).isNull());
    }

    @Test
    void sharesAndPercentagesUseTheLargestRemaindersAndKeepTheWeights() {
        assertThat(amounts(SplitCalculator.split(SplitType.SHARES, 1000, List.of(
                new SplitCalculator.Input(A, null, 1), new SplitCalculator.Input(B, null, 2),
                new SplitCalculator.Input(C, null, 0))))).containsExactly(333L, 667L, 0L);
        List<SplitCalculator.Part> percent = SplitCalculator.split(SplitType.PERCENT, 999, List.of(
                new SplitCalculator.Input(A, null, 50), new SplitCalculator.Input(B, null, 25),
                new SplitCalculator.Input(C, null, 25)));
        // 499.5, 249.75 and 249.75: the two units left go to the larger remainders.
        assertThat(amounts(percent)).containsExactly(499L, 250L, 250L);
        assertThat(percent).extracting(SplitCalculator.Part::weight).containsExactly(50, 25, 25);
    }

    @Test
    void exactAmountsMustAddUp() {
        assertThat(amounts(SplitCalculator.split(SplitType.EXACT, 300, List.of(
                new SplitCalculator.Input(B, 100L, null), new SplitCalculator.Input(A, 200L, null)))))
                .containsExactly(200L, 100L);
        assertThatThrownBy(() -> SplitCalculator.split(SplitType.EXACT, 300, List.of(
                new SplitCalculator.Input(A, 100L, null)))).hasMessageContaining("add up to 100, not 300");
        assertThatThrownBy(() -> SplitCalculator.split(SplitType.EXACT, 300, List.of(
                new SplitCalculator.Input(A, null, null)))).hasMessageContaining("amount");
    }

    @Test
    void whatCantBeSplitIsRefused() {
        SplitCalculator.Input a = new SplitCalculator.Input(A, null, 1);
        assertThatThrownBy(() -> SplitCalculator.split(SplitType.EQUAL, 0, List.of(a)))
                .hasMessageContaining("above zero");
        assertThatThrownBy(() -> SplitCalculator.split(SplitType.EQUAL, 10, List.of()))
                .hasMessageContaining("at least one");
        assertThatThrownBy(() -> SplitCalculator.split(SplitType.EQUAL, 10, List.of(a, a)))
                .hasMessageContaining("one part");
        assertThatThrownBy(() -> SplitCalculator.split(SplitType.PERCENT, 10, List.of(
                new SplitCalculator.Input(A, null, 60)))).hasMessageContaining("100");
        assertThatThrownBy(() -> SplitCalculator.split(SplitType.PERCENT, 10, List.of(
                new SplitCalculator.Input(A, null, null)))).hasMessageContaining("100");
        assertThatThrownBy(() -> SplitCalculator.split(SplitType.SHARES, 10, List.of(
                new SplitCalculator.Input(A, null, 0)))).hasMessageContaining("more than zero");
        assertThatThrownBy(() -> SplitCalculator.split(SplitType.SHARES, 10, List.of(
                new SplitCalculator.Input(A, null, null)))).hasMessageContaining("share");
    }

    @RepeatedTest(50)
    void anySplitAddsUpExactlyWhateverTheOrder() {
        Random random = new Random();
        int travellers = 1 + random.nextInt(9);
        List<SplitCalculator.Input> inputs = new ArrayList<>();
        for (int i = 0; i < travellers; i++) {
            inputs.add(new SplitCalculator.Input(UUID.randomUUID(), null, 1 + random.nextInt(20)));
        }
        long amount = 1 + random.nextInt(1_000_000);
        for (SplitType type : List.of(SplitType.EQUAL, SplitType.SHARES)) {
            List<SplitCalculator.Part> parts = SplitCalculator.split(type, amount, inputs);
            List<SplitCalculator.Input> reversed = new ArrayList<>(inputs);
            Collections.reverse(reversed);

            assertThat(amounts(parts).stream().mapToLong(Long::longValue).sum()).isEqualTo(amount);
            assertThat(SplitCalculator.split(type, amount, reversed)).isEqualTo(parts);
        }
    }
}
