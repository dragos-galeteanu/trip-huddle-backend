package com.triphuddle.api.destination.dto;

import java.time.Instant;
import java.util.UUID;

/**
 * An itinerary's public link, as its travellers see it.
 *
 * @param token the link's token
 * @param url the web page anyone with the link opens
 * @param createdBy the traveller who made it
 * @param createdAt when it was made
 */
public record ShareLinkResponse(String token, String url, UUID createdBy, Instant createdAt) {
}
