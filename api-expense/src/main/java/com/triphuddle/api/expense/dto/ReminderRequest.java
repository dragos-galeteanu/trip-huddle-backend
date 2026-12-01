package com.triphuddle.api.expense.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.UUID;

/**
 * Request body for reminding a traveller that they owe the caller money.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ReminderRequest {

    @NotNull
    private UUID userId;

    // The currency to remind about, or null for the first one they owe the caller in.
    @Size(min = 3, max = 3)
    private String currency;
}
