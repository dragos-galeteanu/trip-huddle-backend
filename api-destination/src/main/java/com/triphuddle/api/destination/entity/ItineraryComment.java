package com.triphuddle.api.destination.entity;

import com.triphuddle.common.entity.BaseJpaEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

/**
 * A traveller's comment on an item of an itinerary, or a reply to one. It follows its place when the item is
 * replaced, and stays on the day, without an item, when the place leaves it.
 */
@Entity
@Table(name = "destination_itinerary_comments")
@Getter
@Setter
@NoArgsConstructor
public class ItineraryComment extends BaseJpaEntity {

    @Column(name = "plan_id", nullable = false)
    private UUID planId;

    @Column(name = "itinerary_id", nullable = false)
    private UUID itineraryId;

    @Column(name = "item_id")
    private UUID itemId;

    @Column(name = "day_number", nullable = false)
    private int dayNumber;

    @Column(name = "place_id")
    private UUID placeId;

    @Column(name = "author_id")
    private UUID authorId;

    // One level only: a reply's parent has no parent.
    @Column(name = "parent_id")
    private UUID parentId;

    @Column(name = "body", nullable = false, length = 2000)
    private String body;

    @Column(name = "edited_at")
    private Instant editedAt;

    @Column(name = "open_report_count", nullable = false)
    private int openReportCount;

    @Column(name = "is_hidden", nullable = false)
    private boolean isHidden;

    @Column(name = "hidden_at")
    private Instant hiddenAt;

    @Column(name = "hidden_by_user_id")
    private UUID hiddenByUserId;

    @Column(name = "hidden_reason", length = 500)
    private String hiddenReason;
}
