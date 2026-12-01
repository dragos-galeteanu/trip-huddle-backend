package com.triphuddle.api.chat.service;

import com.triphuddle.api.chat.dto.ChatEventType;
import com.triphuddle.api.chat.dto.MessageResponse;
import com.triphuddle.api.chat.dto.PollRequest;
import com.triphuddle.api.chat.entity.ChatMessage;
import com.triphuddle.api.chat.entity.Conversation;
import com.triphuddle.api.chat.entity.ConversationParticipant;
import com.triphuddle.api.chat.entity.ConversationType;
import com.triphuddle.api.chat.entity.MessageKind;
import com.triphuddle.api.chat.entity.Poll;
import com.triphuddle.api.chat.entity.PollOption;
import com.triphuddle.api.chat.mapper.ChatMessageMapper;
import com.triphuddle.api.chat.repository.ChatMessageRepository;
import com.triphuddle.common.exception.BusinessRuleException;
import com.triphuddle.common.exception.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.bson.types.ObjectId;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Polls in group chats: one vote per member, changed or taken back until the poll closes, by hand or at its time.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PollService {

    static final Duration LONGEST = Duration.ofDays(14);

    private final MongoTemplate mongoTemplate;
    private final ChatMessageRepository messageRepository;
    private final ConversationService conversationService;
    private final ChatEventPublisher eventPublisher;
    private final ChatMessageMapper messageMapper;

    /**
     * Make the poll a message carries, checking it may be sent there.
     *
     * @param conversation where it is sent
     * @param request the question and options
     * @return the poll, with no votes
     */
    public Poll newPoll(Conversation conversation, PollRequest request) {
        if (conversation.getType() != ConversationType.GROUP) {
            throw new BusinessRuleException(ChatErrorCodes.POLL_GROUP_CHATS_ONLY, "Polls are for group chats only");
        }
        Set<String> seen = new HashSet<>();
        List<PollOption> options = new ArrayList<>();
        for (String label : request.getOptions()) {
            String stripped = label.strip();
            if (!seen.add(stripped.toLowerCase(Locale.ROOT))) {
                throw new IllegalStateException("A poll's options must differ");
            }
            options.add(new PollOption(String.valueOf(options.size() + 1), stripped));
        }
        Instant now = Instant.now();
        Instant closesAt = request.getClosesAt() == null ? null : request.getClosesAt().truncatedTo(ChronoUnit.MILLIS);
        if (closesAt != null && (!closesAt.isAfter(now) || closesAt.isAfter(now.plus(LONGEST)))) {
            throw new IllegalStateException("A poll closes in the future, at most 14 days ahead");
        }
        Poll poll = new Poll();
        poll.setQuestion(request.getQuestion().strip());
        poll.setOptions(options);
        poll.setMultipleChoice(Boolean.TRUE.equals(request.getIsMultipleChoice()));
        poll.setClosesAt(closesAt);
        return poll;
    }

    /**
     * Vote in a poll, replacing the caller's earlier vote.
     *
     * @param messageId the poll's message
     * @param userId the voter
     * @param optionIds the options chosen: one, or several in a multiple-choice poll
     * @return the poll's message
     */
    public MessageResponse vote(String messageId, UUID userId, List<String> optionIds) {
        ChatMessage message = requireVotable(messageId, userId);
        Set<String> chosen = new LinkedHashSet<>(optionIds);
        Set<String> offered = new HashSet<>();
        message.getPoll().getOptions().forEach(option -> offered.add(option.id()));
        if (!offered.containsAll(chosen)) {
            throw new IllegalStateException("Choose among the poll's options");
        }
        if (!message.getPoll().isMultipleChoice() && chosen.size() > 1) {
            throw new IllegalStateException("This poll takes one option");
        }
        return change(message, userId, new Update().set(voteField(userId), List.copyOf(chosen)));
    }

    /**
     * Take back the caller's vote; taking back none changes nothing.
     *
     * @param messageId the poll's message
     * @param userId the voter
     * @return the poll's message
     */
    public MessageResponse withdraw(String messageId, UUID userId) {
        ChatMessage message = requireVotable(messageId, userId);
        return change(message, userId, new Update().unset(voteField(userId)));
    }

    /**
     * Close a poll by hand: its author or a group admin, which the policy checks. Closing a closed poll changes
     * nothing.
     *
     * @param messageId the poll's message
     * @param userId who closes it
     * @return the poll's message
     */
    public MessageResponse close(String messageId, UUID userId) {
        ChatMessage message = requirePoll(messageId);
        ChatMessage closed = mongoTemplate.findAndModify(open(message.getId(), null),
                new Update().set("poll.closedAt", Instant.now()).set("poll.closedBy", userId),
                FindAndModifyOptions.options().returnNew(true), ChatMessage.class);
        if (closed == null) {
            return messageMapper.toResponse(requirePoll(messageId));
        }
        log.info("Poll closed [messageId={}, userId={}]", messageId, userId);
        return announced(closed);
    }

    /**
     * Close the polls past their closing time, telling their chats.
     *
     * @return how many were closed
     */
    public int closeDue() {
        Instant now = Instant.now();
        List<ChatMessage> due = mongoTemplate.find(new Query(Criteria.where("kind").is(MessageKind.POLL)
                .and("deletedAt").is(null).and("poll.closedAt").is(null).and("poll.closesAt").lte(now))
                .limit(100), ChatMessage.class);
        int closed = 0;
        for (ChatMessage poll : due) {
            // Conditional, so a poll closed meanwhile by hand, or by another instance, keeps its own closing.
            ChatMessage updated = mongoTemplate.findAndModify(open(poll.getId(), null),
                    new Update().set("poll.closedAt", poll.getPoll().getClosesAt()),
                    FindAndModifyOptions.options().returnNew(true), ChatMessage.class);
            if (updated != null) {
                closed++;
                announced(updated);
            }
        }
        return closed;
    }

    // One write, on a poll still open, so a vote never lands after it closes and two voters never clash.
    private MessageResponse change(ChatMessage message, UUID userId, Update update) {
        ChatMessage updated = mongoTemplate.findAndModify(open(message.getId(), Instant.now()), update,
                FindAndModifyOptions.options().returnNew(true), ChatMessage.class);
        if (updated == null) {
            throw new BusinessRuleException(ChatErrorCodes.POLL_CLOSED, "The poll is closed");
        }
        log.info("Poll vote changed [messageId={}, userId={}]", message.getId(), userId);
        return announced(updated);
    }

    private MessageResponse announced(ChatMessage poll) {
        MessageResponse response = messageMapper.toResponse(poll);
        eventPublisher.publish(conversationService.audienceOf(poll), ChatEventType.MESSAGE_UPDATED,
                poll.getConversationId(), response);
        return response;
    }

    // An undeleted poll not closed by hand and, when a time is given, not past its closing time.
    private static Query open(ObjectId id, Instant at) {
        Criteria criteria = Criteria.where("_id").is(id).and("deletedAt").is(null).and("poll.closedAt").is(null);
        if (at != null) {
            criteria = criteria.orOperator(Criteria.where("poll.closesAt").is(null),
                    Criteria.where("poll.closesAt").gt(at));
        }
        return new Query(criteria);
    }

    private ChatMessage requireVotable(String messageId, UUID userId) {
        ChatMessage message = requirePoll(messageId);
        if (message.getDeletedAt() != null) {
            throw new IllegalStateException("The poll was deleted");
        }
        ConversationParticipant participant =
                conversationService.requireActiveParticipant(message.getConversationId(), userId);
        conversationService.requireWritable(participant.getConversation(), userId);
        return message;
    }

    private ChatMessage requirePoll(String messageId) {
        return (messageId == null || !ObjectId.isValid(messageId) ? Optional.<ChatMessage>empty()
                : messageRepository.findById(new ObjectId(messageId)))
                .filter(message -> message.getKind() == MessageKind.POLL)
                .orElseThrow(() -> new ResourceNotFoundException("Poll with id=%s not found".formatted(messageId)));
    }

    private static String voteField(UUID userId) {
        return "poll.votes." + userId;
    }
}
