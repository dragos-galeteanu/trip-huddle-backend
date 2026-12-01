package com.triphuddle.api.destination.dto;

import java.util.List;
import java.util.UUID;

/**
 * The votes on one thing.
 *
 * @param up how many voted up
 * @param down how many voted down
 * @param mine the caller's vote: 1, -1, or 0 if they haven't voted
 * @param voterIds up to 10 voters, the most recent first, for avatars
 */
public record VotesResponse(int up, int down, int mine, List<UUID> voterIds) {

    public static final VotesResponse NONE = new VotesResponse(0, 0, 0, List.of());
}
