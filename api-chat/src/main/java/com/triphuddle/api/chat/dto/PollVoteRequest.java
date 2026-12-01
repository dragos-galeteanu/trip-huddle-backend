package com.triphuddle.api.chat.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * A voter's choice in a poll, replacing any earlier one.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class PollVoteRequest {

    @NotNull(message = "Choose at least one option")
    @Size(min = 1, max = 6, message = "Choose 1 to 6 options")
    private List<String> optionIds;
}
