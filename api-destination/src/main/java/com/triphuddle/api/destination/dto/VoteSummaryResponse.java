package com.triphuddle.api.destination.dto;

import com.triphuddle.api.destination.entity.VoteTargetType;

import java.util.UUID;

/**
 * The votes on one thing in a trip.
 *
 * @param targetType what kind of thing
 * @param targetId its ID: an item's, or a place's for PLAN_PLACE
 * @param votes the votes
 */
public record VoteSummaryResponse(VoteTargetType targetType, UUID targetId, VotesResponse votes) {
}
