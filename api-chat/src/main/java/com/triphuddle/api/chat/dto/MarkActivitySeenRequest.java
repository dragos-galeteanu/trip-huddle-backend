package com.triphuddle.api.chat.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * Marks the activity feed seen up to a moment.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class MarkActivitySeenRequest {

    // The newest entry's occurredAt the user saw; now when absent. A later moment than now counts as now.
    private Instant upTo;
}
