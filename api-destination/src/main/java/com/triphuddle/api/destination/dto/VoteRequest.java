package com.triphuddle.api.destination.dto;

import com.triphuddle.api.destination.entity.VoteTargetType;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.UUID;

/**
 * Request body for voting on something in a trip.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class VoteRequest {

    @NotNull
    private VoteTargetType targetType;

    // An item's ID, or a place's ID for PLAN_PLACE.
    @NotNull
    private UUID targetId;

    // 1 for up, -1 for down.
    @NotNull
    private Integer value;
}
