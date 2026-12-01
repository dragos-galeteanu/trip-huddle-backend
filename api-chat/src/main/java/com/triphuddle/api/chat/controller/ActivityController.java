package com.triphuddle.api.chat.controller;

import com.triphuddle.api.chat.dto.ActivityResponse;
import com.triphuddle.api.chat.dto.ActivityUnreadResponse;
import com.triphuddle.api.chat.dto.MarkActivitySeenRequest;
import com.triphuddle.api.chat.service.ActivityService;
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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * REST endpoint for the caller's activity feed under {@code /api/v1/chats/activity}.
 */
@RestController
@RequestMapping("/api/v1/chats/activity")
@RequiredArgsConstructor
@Tag(name = "Activity")
public class ActivityController {

    private final ActivityService activityService;

    /**
     * Get a page of the caller's activity feed, newest first.
     *
     * @param groupId only this group's, or null
     * @param planId only this trip plan's, or null
     * @param filter the cursor and page size
     * @param authentication the caller
     * @return a page of entries
     */
    @GetMapping
    @PreAuthorize("@ActivityPolicy.canGetAll(authentication)")
    public ResponseEntity<CursorPaginated<ActivityResponse>> getFeed(@RequestParam(required = false) UUID groupId,
                                                                     @RequestParam(required = false) UUID planId,
                                                                     @Valid @ModelAttribute CursorPaginationFilter filter,
                                                                     Authentication authentication) {
        return ResponseEntity.ok(activityService.getFeed(SecurityUtils.extractUserId(authentication), groupId, planId,
                filter));
    }

    /**
     * Get how many feed entries are new to the caller, for the bell.
     *
     * @param authentication the caller
     * @return the count, capped at 99, and how far they have seen
     */
    @GetMapping("/unread-count")
    @Operation(summary = "Count my new activity, for the bell")
    @PreAuthorize("@ActivityPolicy.canGetAll(authentication)")
    public ResponseEntity<ActivityUnreadResponse> unread(Authentication authentication) {
        return ResponseEntity.ok(activityService.unreadOf(SecurityUtils.extractUserId(authentication)));
    }

    /**
     * Mark the caller's feed seen, up to a moment or now; the marker never moves back.
     *
     * @param request when they saw up to, or empty for now
     * @param authentication the caller
     * @return the count left and the marker
     */
    @PutMapping("/seen")
    @Operation(summary = "Mark my activity seen")
    @PreAuthorize("@ActivityPolicy.canGetAll(authentication)")
    public ResponseEntity<ActivityUnreadResponse> markSeen(
            @RequestBody(required = false) MarkActivitySeenRequest request, Authentication authentication) {
        return ResponseEntity.ok(activityService.markSeen(SecurityUtils.extractUserId(authentication),
                request == null ? null : request.getUpTo()));
    }
}
