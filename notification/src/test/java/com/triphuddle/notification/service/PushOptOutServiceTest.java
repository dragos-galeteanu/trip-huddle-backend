package com.triphuddle.notification.service;

import com.triphuddle.amqp.user.UserNotificationSettingsUpdatedEvent;
import com.triphuddle.notification.entity.PushOptOut;
import com.triphuddle.notification.repository.PushOptOutRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;

class PushOptOutServiceTest {

    private final PushOptOutRepository repository = mock(PushOptOutRepository.class);
    private final PushOptOutService service = new PushOptOutService(repository);
    private final UUID ana = UUID.randomUUID();
    private final Instant at = Instant.parse("2026-12-01T10:00:00Z");

    @Test
    void newSettingsAreKeptAndAnOlderCopyArrivingLateIsIgnored() {
        PushOptOut kept = new PushOptOut();
        kept.setUserId(ana);
        kept.setDisabledTypes(Set.of("CHAT_MESSAGE"));
        kept.setChangedAt(at);
        given(repository.findByUserId(ana)).willReturn(Optional.empty(), Optional.of(kept));

        service.apply(new UserNotificationSettingsUpdatedEvent(ana, List.of("CHAT_MESSAGE"), at));
        service.apply(new UserNotificationSettingsUpdatedEvent(ana, List.of(), at.minusSeconds(60)));

        ArgumentCaptor<PushOptOut> saved = ArgumentCaptor.forClass(PushOptOut.class);
        then(repository).should().save(saved.capture());
        assertThat(saved.getValue().getDisabledTypes()).containsExactly("CHAT_MESSAGE");
        then(repository).should(never()).delete(any());
    }

    @Test
    void everythingOnAgainRemovesTheCopy() {
        PushOptOut kept = new PushOptOut();
        kept.setUserId(ana);
        kept.setChangedAt(at);
        given(repository.findByUserId(ana)).willReturn(Optional.of(kept));

        service.apply(new UserNotificationSettingsUpdatedEvent(ana, List.of(), at.plusSeconds(60)));

        then(repository).should().delete(kept);
    }

    @Test
    void aPushWithoutATypeGoesToEveryone() {
        assertThat(service.recipientsOf(List.of(ana), null)).containsExactly(ana);
        then(repository).shouldHaveNoInteractions();
    }
}
