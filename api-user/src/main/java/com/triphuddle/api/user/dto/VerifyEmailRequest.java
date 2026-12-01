package com.triphuddle.api.user.dto;

import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.UUID;

/**
 * Request body for verifying an email address, sent by the app's page the verification email links to.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder(toBuilder = true)
public class VerifyEmailRequest {

    @NotNull(message = "Token is required")
    private UUID token;
}
