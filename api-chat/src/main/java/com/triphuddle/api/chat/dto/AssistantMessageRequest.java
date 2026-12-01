package com.triphuddle.api.chat.dto;

import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.UUID;

/**
 * Asks Huddle AI about the message being sent; the client adds it when the text mentions {@code @Huddle AI}.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class AssistantMessageRequest {

    // The plan to talk about, or null for the group's next trip.
    private UUID planId;

    // The language to answer in, such as "en" or "pt-BR"; English when missing.
    @Size(max = 16)
    private String languageCode;
}
