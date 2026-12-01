package com.triphuddle.api.destination.dto;

import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.UUID;

/**
 * Request body for reminding a fellow traveller to enter their travel documents.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class VisaReminderRequest {

    @NotNull
    private UUID userId;
}
