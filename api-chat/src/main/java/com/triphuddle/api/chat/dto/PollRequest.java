package com.triphuddle.api.chat.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.List;

/**
 * A poll sent as a message, in a group's chat.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class PollRequest {

    @NotBlank(message = "A poll needs a question")
    @Size(max = 300, message = "A poll's question cannot exceed 300 characters")
    private String question;

    @NotNull(message = "A poll needs options")
    @Size(min = 2, max = 6, message = "A poll has 2 to 6 options")
    private List<@NotBlank(message = "An option needs text") @Size(max = 100,
            message = "An option cannot exceed 100 characters") String> options;

    private Boolean isMultipleChoice = false;

    // Optional; at most 14 days ahead.
    private Instant closesAt;
}
