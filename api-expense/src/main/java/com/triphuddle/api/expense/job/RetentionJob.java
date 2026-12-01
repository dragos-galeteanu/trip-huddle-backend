package com.triphuddle.api.expense.job;

import com.triphuddle.api.expense.service.RetentionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Removes the expenses of groups closed longer than the retention period.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RetentionJob {

    private final RetentionService retentionService;

    /**
     * Remove what is past its retention.
     */
    @Scheduled(cron = "${app.expense.retention-cron:0 15 4 * * *}")
    public void run() {
        int plans = retentionService.removeExpired();
        if (plans > 0) {
            log.info("Expenses of closed groups removed [plans={}]", plans);
        }
    }
}
