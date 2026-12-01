package com.triphuddle.api.destination.controller;

import com.triphuddle.api.destination.dto.ItineraryCommentReportResponse;
import com.triphuddle.api.destination.dto.ItineraryCommentRequest;
import com.triphuddle.api.destination.dto.ItineraryCommentResponse;
import com.triphuddle.api.destination.dto.PendingVotesResponse;
import com.triphuddle.api.destination.dto.ReviewReportRequest;
import com.triphuddle.api.destination.dto.VisaReminderRequest;
import com.triphuddle.api.destination.dto.VoteRequest;
import com.triphuddle.api.destination.dto.VoteSummaryResponse;
import com.triphuddle.api.destination.entity.VoteTargetType;
import com.triphuddle.api.destination.security.DestinationAuthorizationPolicy;
import com.triphuddle.api.destination.trip.ItineraryCommentService;
import com.triphuddle.api.destination.trip.VoteService;
import com.triphuddle.api.destination.visa.VisaReminderService;
import com.triphuddle.common.dto.CursorPaginated;
import com.triphuddle.common.filter.CursorPaginationFilter;
import com.triphuddle.common.security.SecurityUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * What travellers say about their trip: votes, comments on itinerary items and their reports, and reminders to
 * enter travel documents.
 */
@RestController
@RequestMapping("/api/v1/destinations")
@RequiredArgsConstructor
@Tag(name = "Trip votes and comments")
public class TripSocialController {

    private final VoteService voteService;
    private final ItineraryCommentService commentService;
    private final VisaReminderService reminderService;
    private final DestinationAuthorizationPolicy destinationPolicy;

    @PutMapping("/trip-plans/{planId}/votes")
    @Operation(summary = "Vote on an item or destination of a trip")
    @PreAuthorize("@TripPolicy.canUse(authentication, #planId)")
    public ResponseEntity<VoteSummaryResponse> vote(@PathVariable UUID planId, @Valid @RequestBody VoteRequest request,
                                                    Authentication authentication) {
        return ResponseEntity.ok(voteService.vote(planId, request.getTargetType(), request.getTargetId(),
                request.getValue(), SecurityUtils.extractUserId(authentication)));
    }

    @DeleteMapping("/trip-plans/{planId}/votes")
    @Operation(summary = "Take back a vote")
    @PreAuthorize("@TripPolicy.canUse(authentication, #planId)")
    public ResponseEntity<Void> unvote(@PathVariable UUID planId, @RequestParam VoteTargetType targetType,
                                       @RequestParam UUID targetId, Authentication authentication) {
        voteService.unvote(planId, targetType, targetId, SecurityUtils.extractUserId(authentication));
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/trip-plans/{planId}/votes/summary")
    @Operation(summary = "Get the votes on a trip")
    @PreAuthorize("@TripPolicy.canGetById(authentication, #planId)")
    public ResponseEntity<List<VoteSummaryResponse>> votes(@PathVariable UUID planId, Authentication authentication) {
        return ResponseEntity.ok(voteService.summary(planId, SecurityUtils.extractUserId(authentication)));
    }

    @GetMapping("/me/votes/pending")
    @Operation(summary = "Get what I haven't voted on in upcoming trips")
    @PreAuthorize("@TripPolicy.canGetPendingVotes(authentication, #groupId)")
    public ResponseEntity<List<PendingVotesResponse>> pendingVotes(@RequestParam(required = false) UUID groupId,
                                                                   Authentication authentication) {
        return ResponseEntity.ok(voteService.pending(SecurityUtils.extractUserId(authentication), groupId));
    }

    @GetMapping("/itineraries/{itineraryId}/items/{itemId}/comments")
    @Operation(summary = "Get an item's comments")
    @PreAuthorize("@TripPolicy.canReadItinerary(authentication, #itineraryId)")
    public ResponseEntity<CursorPaginated<ItineraryCommentResponse>> itemComments(
            @PathVariable UUID itineraryId, @PathVariable UUID itemId,
            @Valid @ModelAttribute CursorPaginationFilter filter, Authentication authentication) {
        return ResponseEntity.ok(commentService.getForItem(itineraryId, itemId, filter,
                destinationPolicy.isStaff(authentication)));
    }

    @GetMapping("/itineraries/{itineraryId}/comments")
    @Operation(summary = "Get an itinerary's comments, removed stops' included")
    @PreAuthorize("@TripPolicy.canReadItinerary(authentication, #itineraryId)")
    public ResponseEntity<CursorPaginated<ItineraryCommentResponse>> itineraryComments(
            @PathVariable UUID itineraryId, @RequestParam(required = false) Integer dayNumber,
            @Valid @ModelAttribute CursorPaginationFilter filter, Authentication authentication) {
        return ResponseEntity.ok(commentService.getForItinerary(itineraryId, dayNumber, filter,
                destinationPolicy.isStaff(authentication)));
    }

    @PostMapping("/itineraries/{itineraryId}/items/{itemId}/comments")
    @Operation(summary = "Comment on an item, or reply to a comment")
    @PreAuthorize("@TripPolicy.canUseItinerary(authentication, #itineraryId)")
    public ResponseEntity<ItineraryCommentResponse> comment(@PathVariable UUID itineraryId, @PathVariable UUID itemId,
                                                            @Valid @RequestBody ItineraryCommentRequest request,
                                                            Authentication authentication) {
        return new ResponseEntity<>(commentService.create(itineraryId, itemId, request.getBody(),
                request.getParentId(), SecurityUtils.extractUserId(authentication)), HttpStatus.CREATED);
    }

    @PatchMapping("/itinerary-comments/{commentId}")
    @Operation(summary = "Edit my comment")
    @PreAuthorize("@TripPolicy.canEditComment(authentication, #commentId)")
    public ResponseEntity<ItineraryCommentResponse> editComment(@PathVariable UUID commentId,
                                                                @Valid @RequestBody ItineraryCommentRequest request,
                                                                Authentication authentication) {
        return ResponseEntity.ok(commentService.edit(commentId, request.getBody(),
                SecurityUtils.extractUserId(authentication)));
    }

    @DeleteMapping("/itinerary-comments/{commentId}")
    @Operation(summary = "Delete a comment")
    @PreAuthorize("@TripPolicy.canDeleteComment(authentication, #commentId)")
    public ResponseEntity<Void> deleteComment(@PathVariable UUID commentId, Authentication authentication) {
        commentService.delete(commentId, SecurityUtils.extractUserId(authentication));
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/itinerary-comments/{commentId}/report")
    @Operation(summary = "Report a comment")
    @PreAuthorize("@TripPolicy.canReportComment(authentication, #commentId)")
    public ResponseEntity<ItineraryCommentReportResponse> reportComment(
            @PathVariable UUID commentId, @Valid @RequestBody ReviewReportRequest request,
            Authentication authentication) {
        return new ResponseEntity<>(commentService.report(commentId, SecurityUtils.extractUserId(authentication),
                request.getReason()), HttpStatus.CREATED);
    }

    @GetMapping("/itinerary-comment-reports")
    @Operation(summary = "Get comment reports")
    @PreAuthorize("@DestinationPolicy.isStaff(authentication)")
    public ResponseEntity<CursorPaginated<ItineraryCommentReportResponse>> commentReports(
            @RequestParam(defaultValue = "true") boolean isOpen, @Valid @ModelAttribute CursorPaginationFilter filter) {
        return ResponseEntity.ok(commentService.getReports(isOpen, filter));
    }

    @PostMapping("/itinerary-comment-reports/{reportId}/resolve")
    @Operation(summary = "Settle a comment's reports")
    @PreAuthorize("@DestinationPolicy.canManage(authentication)")
    public ResponseEntity<ItineraryCommentReportResponse> resolveCommentReport(@PathVariable UUID reportId,
                                                                               @RequestParam boolean isHiding,
                                                                               Authentication authentication) {
        return ResponseEntity.ok(commentService.resolve(reportId, isHiding,
                SecurityUtils.extractUserId(authentication)));
    }

    @PostMapping("/trip-plans/{planId}/visas/reminders")
    @Operation(summary = "Remind a fellow traveller to enter their travel documents")
    @PreAuthorize("@TripPolicy.canRemindAboutVisas(authentication, #planId)")
    public ResponseEntity<Void> remind(@PathVariable UUID planId, @Valid @RequestBody VisaReminderRequest request,
                                       Authentication authentication) {
        reminderService.remind(planId, request.getUserId(), SecurityUtils.extractUserId(authentication));
        return ResponseEntity.accepted().build();
    }
}
