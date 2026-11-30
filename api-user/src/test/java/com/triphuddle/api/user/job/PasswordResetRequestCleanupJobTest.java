package com.triphuddle.api.user.job;

import com.triphuddle.api.user.repository.PasswordResetRequestRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.mock;

/**
 * USR-9: the form's rate-limit records are kept only for a day.
 */
class PasswordResetRequestCleanupJobTest {

    private final PasswordResetRequestRepository requests = mock(PasswordResetRequestRepository.class);

    @Test
    void deletesTheRequestsOlderThanADay() {
        new PasswordResetRequestCleanupJob(requests).deleteOldRequests();

        ArgumentCaptor<Instant> cutoff = ArgumentCaptor.forClass(Instant.class);
        then(requests).should().deleteCreatedBefore(cutoff.capture());
        assertThat(cutoff.getValue()).isBetween(Instant.now().minus(Duration.ofDays(1)).minusSeconds(5),
                Instant.now().minus(Duration.ofDays(1)));
    }
}
