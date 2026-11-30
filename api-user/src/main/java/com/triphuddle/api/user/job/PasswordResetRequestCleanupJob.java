package com.triphuddle.api.user.job;

import com.triphuddle.api.user.repository.PasswordResetRequestRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;

/**
 * Deletes password reset requests once they are too old to count towards a limit.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class PasswordResetRequestCleanupJob {

    // Well past the hour the limits look at.
    private static final Duration KEPT_FOR = Duration.ofDays(1);

    private final PasswordResetRequestRepository requestRepository;

    /**
     * Delete the requests older than a day.
     */
    @Scheduled(cron = "${app.password-reset.cleanup-cron:0 30 3 * * *}")
    @Transactional
    public void deleteOldRequests() {
        int deleted = requestRepository.deleteCreatedBefore(Instant.now().minus(KEPT_FOR));
        log.info("Deleted old password reset requests [count={}]", deleted);
    }
}
