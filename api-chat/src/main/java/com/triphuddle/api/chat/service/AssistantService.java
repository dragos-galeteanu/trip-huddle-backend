package com.triphuddle.api.chat.service;

import com.triphuddle.amqp.RabbitMQMessageProducer;
import com.triphuddle.amqp.chat.AssistantRequestedContract;
import com.triphuddle.amqp.chat.AssistantRequestedEvent;
import com.triphuddle.amqp.destination.AssistantRepliedEvent;
import com.triphuddle.amqp.destination.TripActivityEvent;
import com.triphuddle.api.chat.config.AssistantProperties;
import com.triphuddle.api.chat.config.ChatProperties;
import com.triphuddle.api.chat.dto.AssistantAllowanceResponse;
import com.triphuddle.api.chat.dto.AssistantMessageRequest;
import com.triphuddle.api.chat.dto.ChatEventType;
import com.triphuddle.api.chat.entity.AssistantInfo;
import com.triphuddle.api.chat.entity.AssistantStatus;
import com.triphuddle.api.chat.entity.ChatMessage;
import com.triphuddle.api.chat.entity.Conversation;
import com.triphuddle.api.chat.entity.ConversationParticipant;
import com.triphuddle.api.chat.entity.ConversationType;
import com.triphuddle.api.chat.entity.MessageKind;
import com.triphuddle.api.chat.mapper.ChatMessageMapper;
import com.triphuddle.api.chat.repository.ChatMessageRepository;
import com.triphuddle.api.chat.repository.UserBlockRepository;
import com.triphuddle.common.exception.BusinessRuleException;
import com.triphuddle.common.exception.TooManyRequestsException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Huddle AI in group chats. Asking posts a placeholder message at once; api-destination answers through RabbitMQ,
 * and the placeholder is filled in, or marked FAILED when no answer comes in time.
 */
@Slf4j
@Service
public class AssistantService {

    private static final String PROPOSED = "PROPOSED";

    static final int MAX_CONTEXT_BODY = 1000;
    private static final String DEFAULT_LANGUAGE = "en";

    private final MongoTemplate mongoTemplate;
    private final ChatMessageRepository messageRepository;
    private final ConversationService conversationService;
    private final UserBlockRepository blockRepository;
    private final ChatEventPublisher eventPublisher;
    private final ChatMessageMapper messageMapper;
    private final PushNotificationService pushService;
    private final RabbitMQMessageProducer messageProducer;
    private final AssistantProperties properties;
    private final Clock clock;

    @Autowired
    public AssistantService(MongoTemplate mongoTemplate, ChatMessageRepository messageRepository,
                            ConversationService conversationService, UserBlockRepository blockRepository,
                            ChatEventPublisher eventPublisher, ChatMessageMapper messageMapper,
                            PushNotificationService pushService, RabbitMQMessageProducer messageProducer,
                            ChatProperties chatProperties) {
        this(mongoTemplate, messageRepository, conversationService, blockRepository, eventPublisher, messageMapper,
                pushService, messageProducer, chatProperties.assistant(), Clock.systemUTC());
    }

    AssistantService(MongoTemplate mongoTemplate, ChatMessageRepository messageRepository,
                     ConversationService conversationService, UserBlockRepository blockRepository,
                     ChatEventPublisher eventPublisher, ChatMessageMapper messageMapper,
                     PushNotificationService pushService, RabbitMQMessageProducer messageProducer,
                     AssistantProperties properties, Clock clock) {
        this.mongoTemplate = mongoTemplate;
        this.messageRepository = messageRepository;
        this.conversationService = conversationService;
        this.blockRepository = blockRepository;
        this.eventPublisher = eventPublisher;
        this.messageMapper = messageMapper;
        this.pushService = pushService;
        this.messageProducer = messageProducer;
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * Check that Huddle AI may be asked here, now, by this user, before their message is saved.
     *
     * @param conversation the conversation
     * @param userId who asks
     * @throws IllegalStateException outside a group's chat, or while it is still answering there
     * @throws TooManyRequestsException past the user's daily requests
     */
    public void requireAllowed(Conversation conversation, UUID userId) {
        if (conversation.getType() != ConversationType.GROUP) {
            throw new BusinessRuleException(ChatErrorCodes.ASSISTANT_GROUP_CHATS_ONLY,
                    "Huddle AI answers in group chats only");
        }
        // Two requests at the same moment can both pass; the second then waits its turn like any other.
        if (mongoTemplate.exists(pending().addCriteria(Criteria.where("conversationId").is(conversation.getId())),
                ChatMessage.class)) {
            throw new BusinessRuleException(ChatErrorCodes.ASSISTANT_BUSY, "Huddle AI is still answering");
        }
        if (askedToday(userId) >= properties.maxRequestsPerUserPerDay()) {
            throw new TooManyRequestsException(ChatErrorCodes.ASSISTANT_DAILY_LIMIT,
                    "You've asked Huddle AI %d times today; try again tomorrow"
                    .formatted(properties.maxRequestsPerUserPerDay()));
        }
    }

    /**
     * Tell a user how many times they may still ask Huddle AI today.
     *
     * @param userId the user
     * @return the daily limit, how many they asked today, and when the count starts again
     */
    public AssistantAllowanceResponse allowanceOf(UUID userId) {
        return new AssistantAllowanceResponse(properties.maxRequestsPerUserPerDay(), (int) askedToday(userId),
                dayStart().plus(Duration.ofDays(1)));
    }

    // Questions count by UTC day, as Huddle AI's placeholders the user asked for since midnight.
    private long askedToday(UUID userId) {
        return mongoTemplate.count(new Query(Criteria.where("kind").is(MessageKind.ASSISTANT)
                .and("assistant.requestedBy").is(userId).and("createdAt").gte(dayStart())), ChatMessage.class);
    }

    private Instant dayStart() {
        return LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC).atStartOfDay(ZoneOffset.UTC).toInstant();
    }

    /**
     * Post Huddle AI's placeholder after the user's message, and ask api-destination for the answer.
     *
     * @param conversation the group's chat
     * @param asked the user's message
     * @param request what to ask about, and in which language
     * @param audience the chat's active participants
     */
    public void ask(Conversation conversation, ChatMessage asked, AssistantMessageRequest request,
                    List<ConversationParticipant> audience) {
        UUID requestId = UUID.randomUUID();
        ChatMessage placeholder = new ChatMessage();
        placeholder.setConversationId(conversation.getId());
        placeholder.setKind(MessageKind.ASSISTANT);
        // Unique with the null sender, as the index on sender and client message ID needs.
        placeholder.setClientMessageId("assistant:" + requestId);
        placeholder.setReplyToMessageId(asked.getId());
        placeholder.setAssistant(new AssistantInfo(requestId, AssistantStatus.PENDING, request.getPlanId(),
                asked.getSenderId(), null, null, null, null));
        ChatMessage saved = messageRepository.save(placeholder);
        eventPublisher.publish(audience.stream().map(ConversationParticipant::getUserId).toList(),
                ChatEventType.MESSAGE_CREATED, conversation.getId(), messageMapper.toResponse(saved));

        String language = request.getLanguageCode() == null || request.getLanguageCode().isBlank()
                ? DEFAULT_LANGUAGE : request.getLanguageCode().strip();
        messageProducer.publishAfterCommit(new AssistantRequestedEvent(requestId, conversation.getId(),
                        conversation.getGroupId(), asked.getSenderId(), request.getPlanId(), asked.getBody(),
                        contextBefore(asked), language), "",
                AssistantRequestedContract.ASSISTANT_REQUESTED_QUEUE_NAME);
        log.info("Huddle AI asked [requestId={}, conversationId={}, requesterId={}]", requestId, conversation.getId(),
                asked.getSenderId());
    }

    /**
     * Fill in the placeholder with api-destination's answer; an answer to a request no longer waited for, or a
     * repeated one, changes nothing.
     *
     * @param event the answer
     */
    public void onReplied(AssistantRepliedEvent event) {
        AssistantStatus status = statusOf(event.status());
        Update update = new Update().set("assistant.status", status).set("assistant.proposalId", event.proposalId())
                .set("assistant.proposalSummary", event.proposalSummary())
                .set("assistant.proposalStatus", event.proposalId() == null ? null : PROPOSED)
                .set("assistant.reason", event.reason())
                .set("body", event.reply()).set("updatedAt", clock.instant());
        ChatMessage answered = mongoTemplate.findAndModify(
                pending().addCriteria(Criteria.where("assistant.requestId").is(event.requestId())), update,
                FindAndModifyOptions.options().returnNew(true), ChatMessage.class);
        if (answered == null) {
            log.info("Huddle AI answer no longer waited for [requestId={}]", event.requestId());
            return;
        }
        Conversation conversation = conversationService.requireConversation(answered.getConversationId());
        List<ConversationParticipant> audience = conversationService.activeParticipants(conversation.getId());
        if (status == AssistantStatus.READY) {
            conversationService.recordNewMessage(conversation, answered);
            pushService.notifyAssistantReply(conversation, answered, audience);
        }
        eventPublisher.publish(audience.stream().map(ConversationParticipant::getUserId).toList(),
                ChatEventType.MESSAGE_UPDATED, conversation.getId(), messageMapper.toResponse(answered));
        log.info("Huddle AI answered [requestId={}, status={}]", event.requestId(), status);
    }

    /**
     * Show on Huddle AI's message what became of its proposal: applied, rejected, stale or expired. Only an open
     * proposal's status changes, so a repeated or late event changes nothing.
     *
     * @param event the proposal's change, from api-destination
     */
    public void onProposalDecided(TripActivityEvent event) {
        String decided = switch (event.type()) {
            case PROPOSAL_APPLIED -> "APPLIED";
            case PROPOSAL_REJECTED -> "REJECTED";
            case PROPOSAL_STALE -> "STALE";
            case PROPOSAL_EXPIRED -> "EXPIRED";
            default -> null;
        };
        if (decided == null || event.targetId() == null) {
            return;
        }
        ChatMessage updated = mongoTemplate.findAndModify(new Query(Criteria.where("assistant.proposalId")
                        .is(event.targetId()).and("assistant.proposalStatus").in(Arrays.asList(null, PROPOSED))),
                new Update().set("assistant.proposalStatus", decided).set("updatedAt", clock.instant()),
                FindAndModifyOptions.options().returnNew(true), ChatMessage.class);
        if (updated == null) {
            log.info("Proposal already decided, or not in a chat [proposalId={}, status={}]", event.targetId(),
                    decided);
            return;
        }
        eventPublisher.publish(conversationService.activeParticipantIds(updated.getConversationId()),
                ChatEventType.MESSAGE_UPDATED, updated.getConversationId(), messageMapper.toResponse(updated));
        log.info("Proposal status shown [proposalId={}, status={}]", event.targetId(), decided);
    }

    /**
     * Mark FAILED the placeholders whose answer is late, so the group can ask again.
     *
     * @return how many were marked
     */
    public int failOverdue() {
        Instant cutoff = clock.instant().minus(Duration.ofMinutes(properties.pendingTimeoutMinutes()));
        List<ChatMessage> overdue = mongoTemplate.find(pending().addCriteria(Criteria.where("createdAt").lt(cutoff))
                .limit(100), ChatMessage.class);
        int failed = 0;
        for (ChatMessage message : overdue) {
            // Conditional, so an answer arriving meanwhile, or another instance, wins without a clash.
            ChatMessage timedOut = mongoTemplate.findAndModify(pending().addCriteria(Criteria.where("_id")
                            .is(message.getId())),
                    new Update().set("assistant.status", AssistantStatus.FAILED).set("assistant.reason", "TIMEOUT")
                            .set("updatedAt", clock.instant()),
                    FindAndModifyOptions.options().returnNew(true), ChatMessage.class);
            if (timedOut != null) {
                failed++;
                eventPublisher.publish(conversationService.activeParticipantIds(timedOut.getConversationId()),
                        ChatEventType.MESSAGE_UPDATED, timedOut.getConversationId(),
                        messageMapper.toResponse(timedOut));
            }
        }
        return failed;
    }

    // The chat's latest participants' messages before the question, oldest first: none deleted, none by someone
    // the asker blocks or is blocked by, each cut short.
    private List<AssistantRequestedEvent.ContextMessage> contextBefore(ChatMessage asked) {
        Query query = new Query(Criteria.where("conversationId").is(asked.getConversationId())
                .and("_id").lt(asked.getId()).and("deletedAt").is(null)
                .orOperator(Criteria.where("kind").is(MessageKind.USER), Criteria.where("kind").exists(false)))
                .with(Sort.by(Sort.Direction.DESC, "_id")).limit(properties.contextMessages());
        List<ChatMessage> latest = mongoTemplate.find(query, ChatMessage.class);
        Set<UUID> authors = latest.stream().map(ChatMessage::getSenderId).collect(Collectors.toSet());
        Set<UUID> blocked = authors.isEmpty() ? Set.of() : blockRepository.findBlockedEitherWay(asked.getSenderId(),
                authors);
        List<AssistantRequestedEvent.ContextMessage> context = new ArrayList<>();
        for (ChatMessage message : latest) {
            if (message.getBody() != null && !blocked.contains(message.getSenderId())) {
                String body = message.getBody().length() <= MAX_CONTEXT_BODY ? message.getBody()
                        : message.getBody().substring(0, MAX_CONTEXT_BODY);
                context.add(new AssistantRequestedEvent.ContextMessage(message.getSenderId(), body,
                        message.getCreatedAt()));
            }
        }
        Collections.reverse(context);
        return context;
    }

    private static Query pending() {
        return new Query(Criteria.where("kind").is(MessageKind.ASSISTANT).and("assistant.status")
                .is(AssistantStatus.PENDING));
    }

    private static AssistantStatus statusOf(String status) {
        try {
            AssistantStatus parsed = AssistantStatus.valueOf(status);
            return parsed == AssistantStatus.PENDING ? AssistantStatus.FAILED : parsed;
        } catch (IllegalArgumentException | NullPointerException e) {
            return AssistantStatus.FAILED;
        }
    }
}
