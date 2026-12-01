package com.triphuddle.api.destination.entity;

import com.triphuddle.common.entity.BaseJpaEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.UUID;

/**
 * A change to a trip Huddle AI proposed in a group's chat, which any traveller may apply or reject.
 */
@Entity
@Table(name = "destination_assistant_proposals",
        uniqueConstraints = @UniqueConstraint(name = "uk_assistant_proposal_request", columnNames = "request_id"))
@Getter
@Setter
@NoArgsConstructor
public class AssistantProposal extends BaseJpaEntity {

    @Column(name = "plan_id", nullable = false)
    private UUID planId;

    // Null for SUGGEST_PLACES on a plan without an itinerary.
    @Column(name = "itinerary_id")
    private UUID itineraryId;

    @Column(name = "day_number")
    private Integer dayNumber;

    @Column(name = "conversation_id", nullable = false)
    private UUID conversationId;

    @Column(name = "request_id", nullable = false)
    private UUID requestId;

    @Column(name = "requested_by", nullable = false)
    private UUID requestedBy;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, length = 24)
    private ProposalType type;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "payload", nullable = false, columnDefinition = "JSONB")
    private ProposalPayload payload;

    @Column(name = "summary", nullable = false, length = 500)
    private String summary;

    @Column(name = "base_version", nullable = false)
    private int baseVersion;

    @Column(name = "base_day_fingerprint", length = 64)
    private String baseDayFingerprint;

    @Column(name = "walking_km_before")
    private Double walkingKmBefore;

    @Column(name = "walking_km_after")
    private Double walkingKmAfter;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 16)
    private ProposalStatus status;

    @Column(name = "decided_by")
    private UUID decidedBy;

    @Column(name = "decided_at")
    private Instant decidedAt;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;
}
