package com.triphuddle.api.chat.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * STOMP payload a client sends to {@code /app/presence} on opening a trip, every 20 seconds while it stays open,
 * and on leaving it.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class PresenceRequest {

    // What is being viewed: "trip-plan:<planId>".
    private String context;

    // False on leaving; missing means true.
    private Boolean isViewing;
}
