package com.triphuddle.api.destination.controller;

import com.triphuddle.api.destination.dto.ProposalResponse;
import com.triphuddle.api.destination.entity.ProposalStatus;
import com.triphuddle.api.destination.trip.ProposalService;
import com.triphuddle.common.dto.CursorPaginated;
import com.triphuddle.common.filter.CursorPaginationFilter;
import com.triphuddle.common.security.SecurityUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * The changes to a trip Huddle AI proposes in a group's chat: list a plan's, preview, apply or reject.
 */
@RestController
@RequestMapping("/api/v1/destinations")
@RequiredArgsConstructor
@Tag(name = "Huddle AI proposals")
public class AssistantProposalController {

    private final ProposalService proposalService;

    /**
     * List a plan's proposals, newest first: the chat's open votes, or the itinerary's history.
     *
     * @param planId the plan
     * @param status the statuses wanted, any of PROPOSED, APPLIED, REJECTED, STALE, EXPIRED; all when absent
     * @param filter the cursor and page size
     * @param authentication the caller
     * @return a page of proposals
     */
    @GetMapping("/trip-plans/{planId}/assistant-proposals")
    @Operation(summary = "List a plan's proposals, optionally in some statuses")
    @PreAuthorize("@TripPolicy.canGetById(authentication, #planId)")
    public ResponseEntity<CursorPaginated<ProposalResponse>> getForPlan(
            @PathVariable UUID planId, @RequestParam(required = false) List<ProposalStatus> status,
            @Valid @ModelAttribute CursorPaginationFilter filter, Authentication authentication) {
        return ResponseEntity.ok(proposalService.getForPlan(planId, status, filter,
                SecurityUtils.extractUserId(authentication)));
    }

    @GetMapping("/assistant-proposals/{proposalId}")
    @Operation(summary = "Preview a proposal")
    @PreAuthorize("@TripPolicy.canReadProposal(authentication, #proposalId)")
    public ResponseEntity<ProposalResponse> get(@PathVariable UUID proposalId, Authentication authentication) {
        return ResponseEntity.ok(proposalService.get(proposalId, SecurityUtils.extractUserId(authentication)));
    }

    @PostMapping("/assistant-proposals/{proposalId}/apply")
    @Operation(summary = "Apply a proposal to the itinerary; 409 if its day changed since")
    @PreAuthorize("@TripPolicy.canUseProposal(authentication, #proposalId)")
    public ResponseEntity<ProposalResponse> apply(@PathVariable UUID proposalId, Authentication authentication) {
        return ResponseEntity.ok(proposalService.apply(proposalId, SecurityUtils.extractUserId(authentication)));
    }

    @PostMapping("/assistant-proposals/{proposalId}/reject")
    @Operation(summary = "Reject a proposal")
    @PreAuthorize("@TripPolicy.canUseProposal(authentication, #proposalId)")
    public ResponseEntity<ProposalResponse> reject(@PathVariable UUID proposalId, Authentication authentication) {
        return ResponseEntity.ok(proposalService.reject(proposalId, SecurityUtils.extractUserId(authentication)));
    }
}
