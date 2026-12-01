package com.triphuddle.api.chat.service;

import com.triphuddle.amqp.RabbitMQMessageProducer;
import com.triphuddle.amqp.destination.TripActivityEvent;
import com.triphuddle.amqp.expense.ExpenseChangedEvent;
import com.triphuddle.amqp.notification.NotificationPushContract;
import com.triphuddle.amqp.notification.SendPushRequest;
import com.triphuddle.api.chat.entity.ChatMessage;
import com.triphuddle.api.chat.entity.Conversation;
import com.triphuddle.api.chat.entity.ConversationParticipant;
import com.triphuddle.api.chat.entity.ConversationType;
import com.triphuddle.api.chat.entity.UserBlock;
import com.triphuddle.api.chat.repository.ConversationParticipantRepository;
import com.triphuddle.api.chat.repository.ConversationRepository;
import com.triphuddle.api.chat.repository.UserBlockRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Currency;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Asks the notification service to push a new message, or a new comment on a group's trip, to those who should
 * hear about it.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PushNotificationService {

    private final UserBlockRepository userBlockRepository;
    private final ChatUserService chatUserService;
    private final RabbitMQMessageProducer messageProducer;
    private final ConversationRepository conversationRepository;
    private final ConversationParticipantRepository participantRepository;

    /**
     * Push a new message to every active participant but the sender, skipping those who muted or block them.
     *
     * @param conversation the conversation
     * @param message the new message
     * @param participants the active participants of the conversation
     * @param preview the text to show in the notification
     */
    public void notifyNewMessage(Conversation conversation, ChatMessage message,
                                 List<ConversationParticipant> participants, String preview) {
        Instant now = Instant.now();
        List<UUID> candidates = participants.stream()
                .filter(participant -> !participant.getUserId().equals(message.getSenderId()))
                .filter(participant -> !participant.isMutedAt(now))
                .map(ConversationParticipant::getUserId)
                .toList();
        if (candidates.isEmpty()) {
            return;
        }

        // In a group chat a blocked sender's messages are still shown, but they should not buzz a phone.
        Set<UUID> blockers = userBlockRepository
                .findByBlockedIdAndBlockerIdInAndDeletedAtIsNull(message.getSenderId(), candidates).stream()
                .map(UserBlock::getBlockerId)
                .collect(Collectors.toSet());
        Set<UUID> inactive = chatUserService.findInactive(candidates);

        List<UUID> recipients = candidates.stream()
                .filter(userId -> !blockers.contains(userId) && !inactive.contains(userId))
                .toList();
        if (recipients.isEmpty()) {
            return;
        }

        // Group chats show the group's name and support chats the ticket's subject.
        String title = conversation.getType() != ConversationType.PRIVATE && conversation.getName() != null
                ? conversation.getName()
                : "New message";
        Map<String, String> data = Map.of(
                "type", "CHAT_MESSAGE",
                "conversationId", conversation.getId().toString(),
                "messageId", message.getId().toHexString(),
                "senderId", message.getSenderId().toString()
        );
        SendPushRequest request = new SendPushRequest(recipients, title, preview, data);

        messageProducer.publishAfterCommit(request, "", NotificationPushContract.PUSH_QUEUE_NAME);
        log.info("Push requested for chat message [messageId={}, recipients={}]", message.getId(), recipients.size());
    }

    /**
     * Push a new comment on a group's trip to its travellers in the group's chat, but the author, skipping those
     * who muted the chat or block the author. A user's own trip has nobody else to tell.
     *
     * @param event the comment's activity
     */
    public void notifyTripComment(TripActivityEvent event) {
        List<UUID> recipients = groupTravellersToBuzz(event.groupId(), event.travellerUserIds(), event.actorUserId());
        if (recipients.isEmpty()) {
            return;
        }

        Map<String, String> params = event.params();
        Map<String, String> data = new HashMap<>();
        data.put("type", "TRIP_COMMENT");
        data.put("planId", event.planId().toString());
        data.put("commentId", String.valueOf(event.targetId()));
        if (event.itineraryId() != null) {
            data.put("itineraryId", event.itineraryId().toString());
        }
        if (params.containsKey("itemId")) {
            data.put("itemId", params.get("itemId"));
        }
        String title = params.getOrDefault("planTitle", "New comment on your trip");
        messageProducer.publishAfterCommit(new SendPushRequest(recipients, title,
                params.getOrDefault("preview", "New comment"), data), "", NotificationPushContract.PUSH_QUEUE_NAME);
        log.info("Push requested for trip comment [commentId={}, recipients={}]", event.targetId(),
                recipients.size());
    }

    /**
     * Push Huddle AI's answer to the group chat's active participants who haven't muted it.
     *
     * @param conversation the group's chat
     * @param message the answer
     * @param participants the active participants
     */
    public void notifyAssistantReply(Conversation conversation, ChatMessage message,
                                     List<ConversationParticipant> participants) {
        Instant now = Instant.now();
        List<UUID> candidates = participants.stream().filter(participant -> !participant.isMutedAt(now))
                .map(ConversationParticipant::getUserId).toList();
        Set<UUID> inactive = candidates.isEmpty() ? Set.of() : chatUserService.findInactive(candidates);
        List<UUID> recipients = candidates.stream().filter(userId -> !inactive.contains(userId)).toList();
        if (recipients.isEmpty()) {
            return;
        }
        Map<String, String> data = Map.of(
                "type", "ASSISTANT_REPLY",
                "conversationId", conversation.getId().toString(),
                "messageId", message.getId().toHexString()
        );
        messageProducer.publishAfterCommit(new SendPushRequest(recipients,
                conversation.getName() == null ? "Huddle AI replied" : conversation.getName(),
                "Huddle AI: " + ConversationService.preview(message), data), "",
                NotificationPushContract.PUSH_QUEUE_NAME);
        log.info("Push requested for Huddle AI reply [messageId={}, recipients={}]", message.getId(),
                recipients.size());
    }

    /**
     * Push a new expense on a group's trip to its travellers in the group's chat, with the same exclusions as a trip
     * comment's.
     *
     * @param event the expense's change
     */
    public void notifyNewExpense(ExpenseChangedEvent event) {
        List<UUID> recipients = groupTravellersToBuzz(event.groupId(), event.travellerUserIds(), event.actorUserId());
        if (recipients.isEmpty()) {
            return;
        }
        Map<String, String> data = Map.of("type", "EXPENSE_CREATED", "planId", event.planId().toString(),
                "expenseId", String.valueOf(event.targetId()));
        messageProducer.publishAfterCommit(new SendPushRequest(recipients, "New expense",
                "%s: %s".formatted(event.title(), money(event.amountMinor(), event.currency())), data), "",
                NotificationPushContract.PUSH_QUEUE_NAME);
        log.info("Push requested for a new expense [expenseId={}, recipients={}]", event.targetId(),
                recipients.size());
    }

    // The travellers of a group's trip who are active in its chat, but the actor, those who muted the chat, block the
    // actor, or are inactive. A user's own trip, or one without an actor, has nobody to buzz.
    private List<UUID> groupTravellersToBuzz(UUID groupId, List<UUID> travellerUserIds, UUID actorUserId) {
        if (groupId == null || actorUserId == null) {
            return List.of();
        }
        Optional<Conversation> conversation = conversationRepository.findByGroupId(groupId);
        if (conversation.isEmpty()) {
            return List.of();
        }
        Instant now = Instant.now();
        Set<UUID> travellers = Set.copyOf(travellerUserIds);
        List<UUID> candidates = participantRepository.findByConversationIdAndLeftAtIsNull(conversation.get().getId())
                .stream()
                .filter(participant -> travellers.contains(participant.getUserId()))
                .filter(participant -> !participant.getUserId().equals(actorUserId))
                .filter(participant -> !participant.isMutedAt(now))
                .map(ConversationParticipant::getUserId)
                .toList();
        if (candidates.isEmpty()) {
            return List.of();
        }
        Set<UUID> blockers = userBlockRepository
                .findByBlockedIdAndBlockerIdInAndDeletedAtIsNull(actorUserId, candidates).stream()
                .map(UserBlock::getBlockerId)
                .collect(Collectors.toSet());
        Set<UUID> inactive = chatUserService.findInactive(candidates);
        return candidates.stream().filter(userId -> !blockers.contains(userId) && !inactive.contains(userId))
                .toList();
    }

    // "84.50 EUR": the amount with its currency's own decimals, two when the JDK doesn't know it.
    static String money(long amountMinor, String currency) {
        int digits;
        try {
            digits = Math.max(0, Currency.getInstance(currency).getDefaultFractionDigits());
        } catch (IllegalArgumentException | NullPointerException e) {
            digits = 2;
        }
        return BigDecimal.valueOf(amountMinor, digits).toPlainString() + " " + currency;
    }
}
