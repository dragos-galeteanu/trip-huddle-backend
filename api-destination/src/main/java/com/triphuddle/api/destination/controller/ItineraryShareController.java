package com.triphuddle.api.destination.controller;

import com.triphuddle.api.destination.dto.ShareLinkResponse;
import com.triphuddle.api.destination.dto.SharedItineraryResponse;
import com.triphuddle.api.destination.trip.ItineraryShareService;
import com.triphuddle.common.security.PublicEndpoint;
import com.triphuddle.common.security.SecurityUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * An itinerary's public, read-only link: its travellers make and revoke it, anyone with it reads the itinerary.
 */
@RestController
@RequestMapping("/api/v1/destinations")
@RequiredArgsConstructor
@Tag(name = "Itinerary sharing")
public class ItineraryShareController {

    private final ItineraryShareService shareService;

    /**
     * Get the itinerary's public link, making it on first use.
     *
     * @param itineraryId the itinerary
     * @param authentication the caller
     * @return the link
     */
    @PostMapping("/itineraries/{itineraryId}/share")
    @Operation(summary = "Share an itinerary by a public link")
    @PreAuthorize("@TripPolicy.canUseItinerary(authentication, #itineraryId)")
    public ResponseEntity<ShareLinkResponse> share(@PathVariable UUID itineraryId, Authentication authentication) {
        return ResponseEntity.ok(shareService.share(itineraryId, SecurityUtils.extractUserId(authentication)));
    }

    /**
     * Get the itinerary's public link, if it has one.
     *
     * @param itineraryId the itinerary
     * @return the link; 404 if it has none
     */
    @GetMapping("/itineraries/{itineraryId}/share")
    @Operation(summary = "Get an itinerary's public link")
    @PreAuthorize("@TripPolicy.canReadItinerary(authentication, #itineraryId)")
    public ResponseEntity<ShareLinkResponse> current(@PathVariable UUID itineraryId) {
        return ResponseEntity.ok(shareService.current(itineraryId));
    }

    /**
     * Revoke the itinerary's public link.
     *
     * @param itineraryId the itinerary
     * @param authentication the caller
     * @return no content
     */
    @DeleteMapping("/itineraries/{itineraryId}/share")
    @Operation(summary = "Revoke an itinerary's public link")
    @PreAuthorize("@TripPolicy.canUseItinerary(authentication, #itineraryId)")
    public ResponseEntity<Void> revoke(@PathVariable UUID itineraryId, Authentication authentication) {
        shareService.revoke(itineraryId, SecurityUtils.extractUserId(authentication));
        return ResponseEntity.noContent().build();
    }

    /**
     * Read a shared itinerary, as it is now.
     *
     * @param token the link's token
     * @return the itinerary, without the travellers, notes, votes or comments
     */
    @GetMapping("/shared-itineraries/{token}")
    @PublicEndpoint("the random token in the link is the credential; it shows no people or private notes")
    @Operation(summary = "Read a shared itinerary by its link")
    public ResponseEntity<SharedItineraryResponse> view(@PathVariable String token) {
        return ResponseEntity.ok(shareService.view(token));
    }
}
