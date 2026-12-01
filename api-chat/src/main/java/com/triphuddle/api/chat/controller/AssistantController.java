package com.triphuddle.api.chat.controller;

import com.triphuddle.api.chat.dto.AssistantAllowanceResponse;
import com.triphuddle.api.chat.service.AssistantService;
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
 * Huddle AI's daily allowance, under {@code /api/v1/chats/assistant}.
 */
@RestController
@RequestMapping("/api/v1/chats/assistant")
@RequiredArgsConstructor
@Tag(name = "Huddle AI")
public class AssistantController {

    private final AssistantService assistantService;

    /**
     * Get how many times the caller may still ask Huddle AI today, so the app can say so before they try.
     *
     * @param authentication the caller
     * @return the limit, today's use and when it resets
     */
    @GetMapping("/allowance")
    @Operation(summary = "Get my Huddle AI questions left today")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<AssistantAllowanceResponse> allowance(Authentication authentication) {
        return ResponseEntity.ok(assistantService.allowanceOf(SecurityUtils.extractUserId(authentication)));
    }
}
