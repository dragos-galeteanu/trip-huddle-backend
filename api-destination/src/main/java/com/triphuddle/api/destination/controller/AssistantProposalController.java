package com.triphuddle.api.destination.controller;

import com.triphuddle.api.destination.dto.ProposalResponse;
import com.triphuddle.api.destination.trip.ProposalService;
import com.triphuddle.common.security.SecurityUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * The changes to a trip Huddle AI proposes in a group's chat: preview, apply or reject.
 */
@RestController
@RequestMapping("/api/v1/destinations/assistant-proposals")
@RequiredArgsConstructor
@Tag(name = "Huddle AI proposals")
public class AssistantProposalController {

    private final ProposalService proposalService;

    @GetMapping("/{proposalId}")
    @Operation(summary = "Preview a proposal")
    @PreAuthorize("@TripPolicy.canReadProposal(authentication, #proposalId)")
    public ResponseEntity<ProposalResponse> get(@PathVariable UUID proposalId, Authentication authentication) {
        return ResponseEntity.ok(proposalService.get(proposalId, SecurityUtils.extractUserId(authentication)));
    }

    @PostMapping("/{proposalId}/apply")
    @Operation(summary = "Apply a proposal to the itinerary; 409 if its day changed since")
    @PreAuthorize("@TripPolicy.canUseProposal(authentication, #proposalId)")
    public ResponseEntity<ProposalResponse> apply(@PathVariable UUID proposalId, Authentication authentication) {
        return ResponseEntity.ok(proposalService.apply(proposalId, SecurityUtils.extractUserId(authentication)));
    }

    @PostMapping("/{proposalId}/reject")
    @Operation(summary = "Reject a proposal")
    @PreAuthorize("@TripPolicy.canUseProposal(authentication, #proposalId)")
    public ResponseEntity<ProposalResponse> reject(@PathVariable UUID proposalId, Authentication authentication) {
        return ResponseEntity.ok(proposalService.reject(proposalId, SecurityUtils.extractUserId(authentication)));
    }
}
