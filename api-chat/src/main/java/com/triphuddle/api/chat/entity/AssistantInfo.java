package com.triphuddle.api.chat.entity;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.UUID;

/**
 * What an {@code ASSISTANT} message holds besides its text: the request it answers, and any change to the trip it
 * proposes, which lives in api-destination.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class AssistantInfo {

    private UUID requestId;

    private AssistantStatus status;

    // The plan asked about, or null for the group's next trip.
    private UUID planId;

    private UUID requestedBy;

    private UUID proposalId;

    private String proposalSummary;

    // Why it is UNAVAILABLE or FAILED: NOT_A_MEMBER, NO_LICENSE, BUDGET or TIMEOUT.
    private String reason;
}
