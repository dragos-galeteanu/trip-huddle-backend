package com.triphuddle.api.expense.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.UUID;

/**
 * One traveller's part of an expense, as entered: an amount for EXACT, a weight for SHARES and PERCENT, nothing for
 * EQUAL.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ShareRequest {

    @NotNull
    private UUID userId;

    @Min(0)
    private Long amountMinor;

    @Min(0)
    private Integer weight;
}
