package com.triphuddle.api.expense.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Money one traveller paid another to settle up.
 *
 * @param id the ID of the settlement
 * @param planId its plan
 * @param fromUserId who paid
 * @param toUserId who was paid
 * @param amountMinor how much, in the currency's minor units
 * @param currency its ISO 4217 code
 * @param settledOn when
 * @param recordedBy who recorded it
 * @param note a note, or null
 * @param createdAt when it was recorded
 */
public record SettlementResponse(UUID id, UUID planId, UUID fromUserId, UUID toUserId, long amountMinor,
                                 String currency, LocalDate settledOn, UUID recordedBy, String note,
                                 Instant createdAt) {
}
