package com.triphuddle.api.destination.entity;

import com.triphuddle.common.entity.BaseJpaEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.UUID;

/**
 * A public, read-only link to an itinerary, made by one of its travellers. Revoking it deletes it; one itinerary has
 * at most one live link (a partial unique index in V5).
 */
@Entity
@Table(name = "destination_itinerary_shares",
        uniqueConstraints = @UniqueConstraint(name = "uk_itinerary_share_token", columnNames = "token"))
@Getter
@Setter
@NoArgsConstructor
public class ItineraryShare extends BaseJpaEntity {

    @Column(name = "itinerary_id", nullable = false)
    private UUID itineraryId;

    @Column(name = "plan_id", nullable = false)
    private UUID planId;

    // 32 random bytes, URL-safe: the link's only credential.
    @Column(name = "token", nullable = false, length = 64)
    private String token;

    @Column(name = "created_by", nullable = false)
    private UUID createdBy;
}
