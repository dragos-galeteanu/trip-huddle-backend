package com.triphuddle.api.expense.dto;

import java.util.UUID;

/**
 * Where the caller stands on one trip in one currency.
 *
 * @param planId the trip plan
 * @param planTitle its title, or null if unknown
 * @param currency the ISO 4217 code
 * @param net positive when the caller is owed, negative when they owe
 */
public record SummaryResponse(UUID planId, String planTitle, String currency, long net) {
}
