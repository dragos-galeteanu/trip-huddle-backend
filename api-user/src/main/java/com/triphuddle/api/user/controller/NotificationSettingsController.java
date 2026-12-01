package com.triphuddle.api.user.controller;

import com.triphuddle.api.user.dto.NotificationSettingResponse;
import com.triphuddle.api.user.dto.UpdateNotificationSettingsRequest;
import com.triphuddle.api.user.service.NotificationSettingsService;
import com.triphuddle.common.security.SecurityUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * The caller's notification settings under {@code /api/v1/users/me/notification-settings}.
 */
@RestController
@RequestMapping("/api/v1/users/me/notification-settings")
@RequiredArgsConstructor
@Tag(name = "Notification settings")
public class NotificationSettingsController {

    private final NotificationSettingsService service;

    /**
     * Get every kind of notification the caller may turn off, and whether they get it, by channel.
     *
     * @param authentication the caller
     * @return one setting per kind
     */
    @GetMapping
    @Operation(summary = "Get my notification settings")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<List<NotificationSettingResponse>> get(Authentication authentication) {
        return ResponseEntity.ok(service.get(SecurityUtils.extractUserId(authentication)));
    }

    /**
     * Turn some of the caller's notifications on or off; those not mentioned stay as they are.
     *
     * @param request the kinds and channels to change
     * @param authentication the caller
     * @return every setting, as changed
     */
    @PutMapping
    @Operation(summary = "Change my notification settings")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<List<NotificationSettingResponse>> update(
            @Valid @RequestBody UpdateNotificationSettingsRequest request, Authentication authentication) {
        return ResponseEntity.ok(service.update(SecurityUtils.extractUserId(authentication), request));
    }
}
