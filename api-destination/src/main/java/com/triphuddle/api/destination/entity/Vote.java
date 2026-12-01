package com.triphuddle.api.destination.entity;

import com.triphuddle.common.entity.BaseJpaEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.UUID;

/**
 * A traveller's up or down vote on something in their trip. Votes are advisory: they never change the trip.
 */
@Entity
@Table(name = "destination_votes")
@Getter
@Setter
@NoArgsConstructor
public class Vote extends BaseJpaEntity {

    @Column(name = "plan_id", nullable = false)
    private UUID planId;

    @Enumerated(EnumType.STRING)
    @Column(name = "target_type", nullable = false, length = 24)
    private VoteTargetType targetType;

    // An item's ID, a place's ID for PLAN_PLACE, or a proposal's ID.
    @Column(name = "target_id", nullable = false)
    private UUID targetId;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    // 1 or -1. Not "value", which JPQL reserves.
    @Column(name = "value", nullable = false)
    private short direction;
}
