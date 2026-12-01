package com.triphuddle.api.chat.service;

import com.triphuddle.api.chat.dto.ChatEventType;
import com.triphuddle.api.chat.dto.PresencePayload;
import com.triphuddle.api.chat.entity.ChatTripPlan;
import com.triphuddle.api.chat.entity.ConversationParticipant;
import com.triphuddle.api.chat.repository.ConversationParticipantRepository;
import com.triphuddle.api.chat.repository.ConversationRepository;
import com.triphuddle.api.chat.repository.UserBlockRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tells fellow travellers who is viewing a trip. Nothing is stored: clients send a heartbeat every 20 seconds and
 * stop showing a viewer once their {@code expiresAt} passes.
 */
@Slf4j
@Service
public class PresenceService {

    static final String TRIP_PLAN_CONTEXT = "trip-plan:";
    static final Duration EXPIRES_AFTER = Duration.ofSeconds(45);
    static final Duration THROTTLE = Duration.ofSeconds(10);
    private static final int MAX_THROTTLE_ENTRIES = 10_000;

    private final TripPlanCopyService planCopyService;
    private final ConversationRepository conversationRepository;
    private final ConversationParticipantRepository participantRepository;
    private final UserBlockRepository blockRepository;
    private final ChatEventPublisher eventPublisher;
    private final Clock clock;

    // Per instance: it only limits noise, so a heartbeat that reaches another instance early does no harm.
    private final Map<String, Instant> lastBroadcast = new ConcurrentHashMap<>();

    @Autowired
    public PresenceService(TripPlanCopyService planCopyService, ConversationRepository conversationRepository,
                           ConversationParticipantRepository participantRepository,
                           UserBlockRepository blockRepository, ChatEventPublisher eventPublisher) {
        this(planCopyService, conversationRepository, participantRepository, blockRepository, eventPublisher,
                Clock.systemUTC());
    }

    PresenceService(TripPlanCopyService planCopyService, ConversationRepository conversationRepository,
                    ConversationParticipantRepository participantRepository, UserBlockRepository blockRepository,
                    ChatEventPublisher eventPublisher, Clock clock) {
        this.planCopyService = planCopyService;
        this.conversationRepository = conversationRepository;
        this.participantRepository = participantRepository;
        this.blockRepository = blockRepository;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
    }

    /**
     * Tell the plan's other travellers the user is viewing it, or stopped. Anything that is not a trip the user
     * shares is dropped silently, as is a heartbeat within 10 seconds of the last one passed on.
     *
     * @param userId the user
     * @param context what they are viewing: "trip-plan:&lt;planId&gt;"
     * @param isViewing false when they left
     * @return how many travellers were told
     */
    @Transactional(readOnly = true)
    public int report(UUID userId, String context, boolean isViewing) {
        Optional<UUID> planId = planIdOf(context);
        List<UUID> others = planId.flatMap(planCopyService::findLive).map(plan -> otherTravellers(plan, userId))
                .orElse(List.of());
        if (others.isEmpty()) {
            log.debug("Presence ignored [userId={}, context={}]", userId, context);
            return 0;
        }

        Instant now = clock.instant();
        String key = userId + "|" + context;
        if (isViewing) {
            Instant last = lastBroadcast.get(key);
            if (last != null && now.isBefore(last.plus(THROTTLE))) {
                return 0;
            }
            forgetOldEntries(now);
            lastBroadcast.put(key, now);
        } else {
            // Leaving always goes through, and the next arrival is not held back.
            lastBroadcast.remove(key);
        }

        Set<UUID> blocked = blockRepository.findBlockedEitherWay(userId, others);
        List<UUID> recipients = others.stream().filter(other -> !blocked.contains(other)).toList();
        eventPublisher.publish(recipients, ChatEventType.PRESENCE, null,
                new PresencePayload(userId, context, isViewing, now.plus(EXPIRES_AFTER)));
        return recipients.size();
    }

    // A user's own plan has no one else to tell. A group's plan is shared by the active members of its chat, and
    // only one of them may report presence on it.
    private List<UUID> otherTravellers(ChatTripPlan plan, UUID userId) {
        if (!"GROUP".equals(plan.getOwnerType()) || plan.getGroupId() == null) {
            return List.of();
        }
        List<UUID> members = conversationRepository.findByGroupId(plan.getGroupId())
                .map(conversation -> participantRepository.findByConversationIdAndLeftAtIsNull(conversation.getId()))
                .orElse(List.of()).stream().map(ConversationParticipant::getUserId).toList();
        if (!members.contains(userId)) {
            return List.of();
        }
        return members.stream().filter(member -> !member.equals(userId)).toList();
    }

    private static Optional<UUID> planIdOf(String context) {
        if (context == null || !context.startsWith(TRIP_PLAN_CONTEXT)) {
            return Optional.empty();
        }
        try {
            return Optional.of(UUID.fromString(context.substring(TRIP_PLAN_CONTEXT.length())));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    // Keeps the map small: an entry past the throttle no longer holds anything back.
    private void forgetOldEntries(Instant now) {
        if (lastBroadcast.size() >= MAX_THROTTLE_ENTRIES) {
            lastBroadcast.values().removeIf(at -> !now.isBefore(at.plus(THROTTLE)));
        }
    }
}
