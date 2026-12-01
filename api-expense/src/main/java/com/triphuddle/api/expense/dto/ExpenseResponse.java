package com.triphuddle.api.expense.dto;

import com.triphuddle.api.expense.entity.ExpenseCategory;
import com.triphuddle.api.expense.entity.SplitType;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * An expense of a trip.
 *
 * @param id the ID of the expense
 * @param planId its plan
 * @param createdBy who recorded it
 * @param paidBy who paid it
 * @param title what it was
 * @param category what it was for
 * @param amountMinor how much, in the currency's minor units
 * @param currency its ISO 4217 code
 * @param spentOn when
 * @param splitType how it is split
 * @param shares each traveller's part
 * @param note a note, or null
 * @param createdAt when it was recorded
 * @param updatedAt when it last changed
 */
public record ExpenseResponse(
        UUID id,
        UUID planId,
        UUID createdBy,
        UUID paidBy,
        String title,
        ExpenseCategory category,
        long amountMinor,
        String currency,
        LocalDate spentOn,
        SplitType splitType,
        List<Share> shares,
        String note,
        Instant createdAt,
        Instant updatedAt
) {

    /**
     * One traveller's part.
     *
     * @param userId the traveller
     * @param amountMinor their part
     * @param weight what was entered for SHARES or PERCENT, or null
     */
    public record Share(UUID userId, long amountMinor, Integer weight) {
    }
}
