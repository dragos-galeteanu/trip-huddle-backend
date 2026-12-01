package com.triphuddle.api.chat.controller;

import com.triphuddle.api.chat.dto.PresenceRequest;
import com.triphuddle.api.chat.service.PresenceService;
import com.triphuddle.common.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;

import java.security.Principal;

/**
 * STOMP endpoint for presence on trips; it is relayed to the plan's other travellers and never stored.
 */
@Slf4j
@Controller
@RequiredArgsConstructor
public class PresenceController {

    private final PresenceService presenceService;

    /**
     * Tell the plan's other travellers the caller is viewing it, or stopped.
     *
     * @param request what the caller is viewing, and whether they still are
     * @param principal the authenticated STOMP session
     */
    @MessageMapping("/presence")
    public void presence(@Payload(required = false) PresenceRequest request, Principal principal) {
        if (!(principal instanceof Authentication authentication) || request == null) {
            // Ignored rather than refused: a stray heartbeat is harmless and not worth an ERROR frame.
            log.debug("Presence ignored: no session or payload");
            return;
        }
        presenceService.report(SecurityUtils.extractUserId(authentication), request.getContext(),
                !Boolean.FALSE.equals(request.getIsViewing()));
    }
}
