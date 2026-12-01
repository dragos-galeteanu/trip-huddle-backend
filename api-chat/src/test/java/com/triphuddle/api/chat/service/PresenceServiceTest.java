package com.triphuddle.api.chat.service;

import com.triphuddle.api.chat.entity.ChatTripPlan;
import com.triphuddle.api.chat.entity.Conversation;
import com.triphuddle.api.chat.entity.ConversationParticipant;
import com.triphuddle.api.chat.repository.ConversationParticipantRepository;
import com.triphuddle.api.chat.repository.ConversationRepository;
import com.triphuddle.api.chat.repository.UserBlockRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

/**
 * CHT-10: the heartbeat throttle, which the integration test cannot wait out.
 */
class PresenceServiceTest {

    static final class MovableClock extends Clock {
        Instant now = Instant.parse("2026-01-01T00:00:00Z");

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    private final TripPlanCopyService plans = mock(TripPlanCopyService.class);
    private final ConversationRepository conversations = mock(ConversationRepository.class);
    private final ConversationParticipantRepository participants = mock(ConversationParticipantRepository.class);
    private final UserBlockRepository blocks = mock(UserBlockRepository.class);
    private final MovableClock clock = new MovableClock();
    private final PresenceService service = new PresenceService(plans, conversations, participants, blocks,
            mock(ChatEventPublisher.class), clock);

    private final UUID ana = UUID.randomUUID();
    private final UUID bob = UUID.randomUUID();
    private final UUID planId = UUID.randomUUID();

    @BeforeEach
    void aGroupPlanSharedByAnaAndBob() {
        UUID groupId = UUID.randomUUID();
        ChatTripPlan plan = new ChatTripPlan();
        plan.setPlanId(planId);
        plan.setOwnerType("GROUP");
        plan.setOwnerId(groupId);
        plan.setGroupId(groupId);
        Conversation conversation = new Conversation();
        conversation.setId(UUID.randomUUID());
        given(plans.findLive(any())).willReturn(Optional.of(plan));
        given(conversations.findByGroupId(groupId)).willReturn(Optional.of(conversation));
        given(participants.findByConversationIdAndLeftAtIsNull(conversation.getId()))
                .willReturn(List.of(participant(ana), participant(bob)));
        given(blocks.findBlockedEitherWay(any(), any())).willReturn(Set.of());
    }

    private static ConversationParticipant participant(UUID userId) {
        ConversationParticipant participant = new ConversationParticipant();
        participant.setUserId(userId);
        return participant;
    }

    @Test
    void aHeartbeatPassesAgainOnceTenSecondsHavePassed() {
        String context = "trip-plan:" + planId;

        assertThat(service.report(ana, context, true)).isEqualTo(1);
        clock.now = clock.now.plusSeconds(9);
        assertThat(service.report(ana, context, true)).isZero();
        clock.now = clock.now.plusSeconds(1);
        assertThat(service.report(ana, context, true)).isEqualTo(1);
    }

    @Test
    void manyViewersDoNotHoldBackOneWhoseLastHeartbeatIsOld() {
        // Enough distinct contexts to make the service drop entries past the throttle.
        for (int i = 0; i < 10_000; i++) {
            service.report(ana, "trip-plan:" + UUID.randomUUID(), true);
        }
        clock.now = clock.now.plusSeconds(10);

        assertThat(service.report(bob, "trip-plan:" + planId, true)).isEqualTo(1);
        assertThat(service.report(bob, "trip-plan:" + planId, true)).as("the new one is kept").isZero();
    }
}
