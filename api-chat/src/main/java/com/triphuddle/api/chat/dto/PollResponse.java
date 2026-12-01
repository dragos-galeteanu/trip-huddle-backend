package com.triphuddle.api.chat.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * A poll as everyone in the chat sees it.
 *
 * @param question what it asks
 * @param options each answer with its votes
 * @param isMultipleChoice true if a voter may choose more than one option
 * @param voterCount how many people voted
 * @param closesAt when it stops taking votes by itself, or null
 * @param closedAt when it stopped taking votes, or null while open
 * @param isClosed true once it takes no more votes
 */
public record PollResponse(
        String question,
        List<Option> options,
        boolean isMultipleChoice,
        int voterCount,
        Instant closesAt,
        Instant closedAt,
        boolean isClosed
) {

    /**
     * An answer and its votes.
     *
     * @param id its ID within the poll
     * @param label its text
     * @param voteCount how many chose it
     * @param voterIds who chose it
     */
    public record Option(String id, String label, int voteCount, List<UUID> voterIds) {
    }
}
