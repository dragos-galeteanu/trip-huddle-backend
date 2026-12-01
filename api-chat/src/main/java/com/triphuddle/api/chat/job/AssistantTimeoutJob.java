package com.triphuddle.api.chat.job;

import com.triphuddle.api.chat.service.AssistantService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Marks FAILED the Huddle AI answers waited for too long, so the group can ask again.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AssistantTimeoutJob {

    private final AssistantService assistantService;

    /**
     * Give up on the answers past their timeout.
     */
    @Scheduled(fixedDelayString = "${app.chat.assistant.timeout-interval-ms:60000}")
    public void run() {
        int failed = assistantService.failOverdue();
        if (failed > 0) {
            log.info("Huddle AI answers given up on [count={}]", failed);
        }
    }
}
