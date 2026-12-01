package com.triphuddle.api.expense.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.util.UUID;

/**
 * Request body for recording money one traveller paid another to settle up.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class SettlementRequest {

    @NotNull
    private UUID fromUserId;

    @NotNull
    private UUID toUserId;

    @NotNull
    @Positive
    private Long amountMinor;

    @NotBlank
    @Size(min = 3, max = 3)
    private String currency;

    @NotNull
    private LocalDate settledOn;

    @Size(max = 500)
    private String note;

    @NotNull
    private UUID clientRequestId;
}
