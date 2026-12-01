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

import java.util.UUID;

/**
 * A question to Huddle AI from a group's chat, kept so its answer finds the trip it was asked about.
 */
@Entity
@Table(name = "destination_assistant_requests",
        uniqueConstraints = @UniqueConstraint(name = "uk_assistant_request", columnNames = "request_id"))
@Getter
@Setter
@NoArgsConstructor
public class AssistantRequest extends BaseJpaEntity {

    // api-chat's ID, which is also the AI job's.
    @Column(name = "request_id", nullable = false)
    private UUID requestId;

    @Column(name = "conversation_id", nullable = false)
    private UUID conversationId;

    @Column(name = "group_id", nullable = false)
    private UUID groupId;

    @Column(name = "requested_by", nullable = false)
    private UUID requestedBy;

    @Column(name = "plan_id")
    private UUID planId;

    @Column(name = "itinerary_id")
    private UUID itineraryId;

    @Column(name = "language_code", nullable = false, length = 16)
    private String languageCode;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 16)
    private AssistantRequestStatus status;
}
