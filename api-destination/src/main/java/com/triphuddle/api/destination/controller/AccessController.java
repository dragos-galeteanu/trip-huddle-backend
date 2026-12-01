package com.triphuddle.api.destination.controller;

import com.triphuddle.api.destination.dto.MyAccessResponse;
import com.triphuddle.api.destination.service.AccessStatusService;
import com.triphuddle.common.security.SecurityUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The caller's access to the service and AI itinerary quota, under {@code /api/v1/destinations/me/access}.
 */
@RestController
@RequestMapping("/api/v1/destinations/me/access")
@RequiredArgsConstructor
@Tag(name = "Access")
public class AccessController {

    private final AccessStatusService accessStatusService;

    /**
     * Get whether the caller, and each of their groups, has access, and the AI itineraries left this month.
     * Any signed-in user may ask, as it tells them only about themselves and their own groups.
     *
     * @param authentication the caller
     * @return their access and their groups'
     */
    @GetMapping
    @Operation(summary = "Get my access and itinerary quota, and my groups'")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<MyAccessResponse> mine(Authentication authentication) {
        return ResponseEntity.ok(accessStatusService.accessOf(SecurityUtils.extractUserId(authentication)));
    }
}
