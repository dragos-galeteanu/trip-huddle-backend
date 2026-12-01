package com.triphuddle.api.chat.entity;

import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * What a {@code POLL} message asks, and the votes. Votes are kept per voter, so changing one is a single atomic
 * write and the counts, worked out from them, always match.
 */
@Data
@NoArgsConstructor
public class Poll {

    private String question;

    private List<PollOption> options = new ArrayList<>();

    private boolean isMultipleChoice;

    // When it stops taking votes by itself, or null to stay open until closed by hand.
    private Instant closesAt;

    private Instant closedAt;

    // Who closed it, or null when it closed at closesAt.
    private UUID closedBy;

    // Each voter's chosen option IDs, by voter ID.
    private Map<String, List<String>> votes = new HashMap<>();
}
