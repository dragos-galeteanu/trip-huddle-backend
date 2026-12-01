package com.triphuddle.api.expense.service;

import com.triphuddle.api.expense.entity.SplitType;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Splits an amount between travellers so the parts always add up to it exactly, in minor units. Rounding is the
 * same every time: what doesn't divide goes one unit at a time to the largest remainders, ties by user ID.
 */
public final class SplitCalculator {

    private SplitCalculator() {
    }

    /**
     * A traveller's part as entered.
     *
     * @param userId the traveller
     * @param amountMinor their amount, for EXACT
     * @param weight their shares or percentage, for SHARES and PERCENT
     */
    public record Input(UUID userId, Long amountMinor, Integer weight) {
    }

    /**
     * A traveller's part as split.
     *
     * @param userId the traveller
     * @param amountMinor their part
     * @param weight what was entered for SHARES or PERCENT, or null
     */
    public record Part(UUID userId, long amountMinor, Integer weight) {
    }

    /**
     * Split an amount.
     *
     * @param type how
     * @param amountMinor the amount, above zero
     * @param inputs each traveller once
     * @return the parts, by user ID, adding up to the amount
     * @throws IllegalStateException if the inputs don't fit the type or don't add up
     */
    public static List<Part> split(SplitType type, long amountMinor, List<Input> inputs) {
        if (amountMinor <= 0) {
            throw new IllegalStateException("An expense is above zero");
        }
        if (inputs.isEmpty()) {
            throw new IllegalStateException("Split an expense between at least one traveller");
        }
        Set<UUID> seen = new HashSet<>();
        for (Input input : inputs) {
            if (!seen.add(input.userId())) {
                throw new IllegalStateException("Each traveller has one part");
            }
        }
        List<Input> ordered = inputs.stream().sorted(Comparator.comparing(Input::userId)).toList();
        return switch (type) {
            case EQUAL -> weighted(amountMinor, ordered.stream().map(input -> new Input(input.userId(), null, 1))
                    .toList(), false);
            case EXACT -> exact(amountMinor, ordered);
            case SHARES -> weighted(amountMinor, ordered, true);
            case PERCENT -> {
                if (ordered.stream().anyMatch(input -> input.weight() == null)
                        || ordered.stream().mapToInt(Input::weight).sum() != 100) {
                    throw new IllegalStateException("Percentages add up to 100");
                }
                yield weighted(amountMinor, ordered, true);
            }
        };
    }

    private static List<Part> exact(long amountMinor, List<Input> ordered) {
        long sum = 0;
        for (Input input : ordered) {
            if (input.amountMinor() == null || input.amountMinor() < 0) {
                throw new IllegalStateException("Give each traveller's amount");
            }
            sum += input.amountMinor();
        }
        if (sum != amountMinor) {
            throw new IllegalStateException("The parts add up to %d, not %d".formatted(sum, amountMinor));
        }
        return ordered.stream().map(input -> new Part(input.userId(), input.amountMinor(), null)).toList();
    }

    // Each part is amount × weight / total, rounded down; the units left go to the largest remainders.
    private static List<Part> weighted(long amountMinor, List<Input> ordered, boolean isWeightKept) {
        if (ordered.stream().anyMatch(input -> input.weight() == null || input.weight() < 0)) {
            throw new IllegalStateException("Give each traveller's share");
        }
        long total = ordered.stream().mapToLong(Input::weight).sum();
        if (total <= 0) {
            throw new IllegalStateException("The shares add up to more than zero");
        }
        BigInteger amount = BigInteger.valueOf(amountMinor);
        BigInteger divisor = BigInteger.valueOf(total);
        long[] parts = new long[ordered.size()];
        long[] remainders = new long[ordered.size()];
        long given = 0;
        for (int i = 0; i < ordered.size(); i++) {
            BigInteger[] division = amount.multiply(BigInteger.valueOf(ordered.get(i).weight()))
                    .divideAndRemainder(divisor);
            parts[i] = division[0].longValueExact();
            remainders[i] = division[1].longValueExact();
            given += parts[i];
        }
        List<Integer> byRemainder = new ArrayList<>();
        for (int i = 0; i < ordered.size(); i++) {
            byRemainder.add(i);
        }
        // Largest remainder first; equal remainders by user ID, as the list already is.
        byRemainder.sort((a, b) -> Long.compare(remainders[b], remainders[a]));
        for (int k = 0; given < amountMinor; k++) {
            int i = byRemainder.get(k % byRemainder.size());
            if (ordered.get(i).weight() > 0) {
                parts[i]++;
                given++;
            }
        }
        List<Part> split = new ArrayList<>();
        for (int i = 0; i < ordered.size(); i++) {
            split.add(new Part(ordered.get(i).userId(), parts[i], isWeightKept ? ordered.get(i).weight() : null));
        }
        return split;
    }
}
