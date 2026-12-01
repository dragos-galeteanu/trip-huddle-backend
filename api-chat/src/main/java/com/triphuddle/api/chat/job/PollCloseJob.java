package com.triphuddle.api.chat.job;

import com.triphuddle.api.chat.service.PollService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Closes the polls past their closing time, so their chats see them closed. Votes after that time are refused
 * whether or not the job ran.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PollCloseJob {

    private final PollService pollService;

    /**
     * Close the polls whose time came.
     */
    @Scheduled(fixedDelayString = "${app.chat.polls.close-interval-ms:60000}")
    public void run() {
        int closed = pollService.closeDue();
        if (closed > 0) {
            log.info("Polls closed at their time [count={}]", closed);
        }
    }
}
