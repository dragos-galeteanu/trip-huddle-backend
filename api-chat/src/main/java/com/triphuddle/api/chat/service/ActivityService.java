package com.triphuddle.api.chat.service;

import com.triphuddle.amqp.destination.ItineraryFinishedEvent;
import com.triphuddle.amqp.destination.TripActivityEvent;
import com.triphuddle.amqp.destination.TripPlanChangedEvent;
import com.triphuddle.amqp.expense.ExpenseChangedEvent;
import com.triphuddle.amqp.group.GroupMembershipCreatedEvent;
import com.triphuddle.api.chat.dto.ActivityResponse;
import com.triphuddle.api.chat.dto.ActivityUnreadResponse;
import com.triphuddle.api.chat.dto.ChatEventType;
import com.triphuddle.api.chat.entity.Activity;
import com.triphuddle.api.chat.entity.ActivityRead;
import com.triphuddle.api.chat.entity.ActivityType;
import com.triphuddle.api.chat.entity.Conversation;
import com.triphuddle.api.chat.entity.ChatMessage;
import com.triphuddle.api.chat.entity.ChatTripPlan;
import com.triphuddle.api.chat.repository.ConversationRepository;
import com.triphuddle.common.dto.CursorPaginated;
import com.triphuddle.common.dto.PageCursor;
import com.triphuddle.common.exception.InvalidFilterException;
import com.triphuddle.common.filter.CursorPaginationFilter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.bson.types.ObjectId;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The activity feed: what happened in the groups and trips a user shares, recorded from other services' events for
 * the users who could see it then. Someone who leaves a group keeps what they saw, and gets nothing new.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ActivityService {

    static final Duration COLLAPSE_WINDOW = Duration.ofMinutes(10);
    static final int MAX_UNREAD = 99;
    // Text a comment's push carries, which the feed doesn't keep: a deleted comment would live on in it.
    private static final Set<String> PARAMS_NOT_KEPT = Set.of("preview");

    private final MongoTemplate mongoTemplate;
    private final TripPlanCopyService planCopyService;
    private final ConversationRepository conversationRepository;
    private final ConversationService conversationService;
    private final ChatEventPublisher eventPublisher;

    /**
     * Record an itinerary written, or failed.
     *
     * @param event the itinerary
     */
    public void onItineraryFinished(ItineraryFinishedEvent event) {
        boolean isReady = "READY".equals(event.status());
        Map<String, String> params = new HashMap<>();
        params.put("planTitle", event.planTitle());
        if (isReady) {
            params.put("dayCount", String.valueOf(event.dayCount()));
        }
        UUID groupId = planCopyService.findLive(event.planId()).map(ChatTripPlan::getGroupId).orElse(null);
        record(isReady ? ActivityType.ITINERARY_READY : ActivityType.ITINERARY_FAILED, event.travellerUserIds(),
                groupId, event.planId(), event.requestedByUserId(), event.itineraryId(), params, Instant.now(),
                "itinerary:" + event.itineraryId() + ":" + event.status());
    }

    /**
     * Record a change to a trip that belongs in the feed: a plan changed or deleted, an itinerary started, a day
     * rewritten, a proposal applied, a comment, a vote.
     *
     * @param event the change
     */
    public void onTripActivity(TripActivityEvent event) {
        ActivityType type = switch (event.type()) {
            case DAY_REWRITTEN -> ActivityType.DAY_REWRITTEN;
            case PROPOSAL_APPLIED -> ActivityType.PROPOSAL_APPLIED;
            case COMMENT_CREATED -> ActivityType.COMMENT_CREATED;
            case VOTE_CHANGED -> ActivityType.VOTE_CHANGED;
            case PLAN_UPDATED -> ActivityType.PLAN_UPDATED;
            case PLAN_DELETED -> ActivityType.PLAN_DELETED;
            case ITINERARY_STARTED -> ActivityType.ITINERARY_STARTED;
            default -> null;
        };
        if (type == null) {
            return;
        }
        Map<String, String> params = new HashMap<>(event.params());
        params.keySet().removeAll(PARAMS_NOT_KEPT);
        Instant at = event.occurredAt() == null ? Instant.now() : event.occurredAt();
        if (type == ActivityType.VOTE_CHANGED && event.actorUserId() != null) {
            recordCollapsed(event, type, "vote:%s:%s".formatted(event.actorUserId(), event.planId()), params, at);
            return;
        }
        if (type == ActivityType.PLAN_UPDATED) {
            recordCollapsed(event, type, "plan-updated:" + event.planId(), params, at);
            return;
        }
        record(type, event.travellerUserIds(), event.groupId(), event.planId(), event.actorUserId(), event.targetId(),
                params, at, "trip:" + event.eventId());
    }

    /**
     * Record a trip plan created.
     *
     * @param event the plan
     */
    public void onTripCreated(TripPlanChangedEvent event) {
        if (!event.isCreated()) {
            return;
        }
        Map<String, String> params = new HashMap<>();
        params.put("title", event.title());
        params.put("startDate", String.valueOf(event.startDate()));
        params.put("endDate", String.valueOf(event.endDate()));
        record(ActivityType.TRIP_CREATED, event.travellerUserIds(), event.groupId(), event.planId(), null,
                event.planId(), params, event.changedAt() == null ? Instant.now() : event.changedAt(),
                "trip-created:" + event.planId());
    }

    /**
     * Record someone joining a group, for its members, them included.
     *
     * @param event the membership
     */
    public void onMemberJoined(GroupMembershipCreatedEvent event) {
        List<UUID> members = conversationRepository.findByGroupId(event.groupId())
                .map(conversation -> conversationService.activeParticipantIds(conversation.getId()))
                .orElse(List.of(event.userId()));
        record(ActivityType.MEMBER_JOINED, members, event.groupId(), null, event.userId(), event.groupMembershipId(),
                Map.of(), Instant.now(), "membership:" + event.groupMembershipId());
    }

    /**
     * Record a poll sent in a group's chat, for the chat's active members.
     *
     * @param conversation the group's chat
     * @param poll the poll's message
     * @param audience the chat's active members
     */
    public void onPollCreated(Conversation conversation, ChatMessage poll, List<UUID> audience) {
        record(ActivityType.POLL_CREATED, audience, conversation.getGroupId(), null, poll.getSenderId(), null,
                Map.of("question", poll.getPoll().getQuestion(), "conversationId", conversation.getId().toString(),
                        "messageId", poll.getId().toHexString()), poll.getCreatedAt() == null ? Instant.now()
                        : poll.getCreatedAt(), "poll:" + poll.getId().toHexString());
    }

    /**
     * Record an expense or a settlement; changes and deletions don't belong in the feed.
     *
     * @param event the change
     */
    public void onExpenseChanged(ExpenseChangedEvent event) {
        ActivityType type = switch (event.type()) {
            case EXPENSE_CREATED -> ActivityType.EXPENSE_ADDED;
            case SETTLEMENT_RECORDED -> ActivityType.SETTLEMENT_RECORDED;
            default -> null;
        };
        if (type == null) {
            return;
        }
        Map<String, String> params = new HashMap<>();
        if (event.title() != null) {
            params.put("title", event.title());
        }
        params.put("amountMinor", String.valueOf(event.amountMinor()));
        params.put("currency", event.currency());
        record(type, event.travellerUserIds(), event.groupId(), event.planId(), event.actorUserId(), event.targetId(),
                params, event.changedAt() == null ? Instant.now() : event.changedAt(), "expense:" + event.eventId());
    }

    /**
     * Forget a deleted user: what they did leaves every feed, and their own feed is gone.
     *
     * @param userId the user
     */
    public void forgetUser(UUID userId) {
        long removed = mongoTemplate.remove(new Query(Criteria.where("actorUserId").is(userId)), Activity.class)
                .getDeletedCount();
        mongoTemplate.updateMulti(new Query(Criteria.where("audienceUserIds").is(userId)),
                new Update().pull("audienceUserIds", userId), Activity.class);
        mongoTemplate.remove(new Query(Criteria.where("userId").is(userId)), ActivityRead.class);
        log.info("Activities of a deleted user forgotten [userId={}, removed={}]", userId, removed);
    }

    /**
     * Count the feed entries new to a user since they last looked, for the bell: those others did, after their
     * marker, at most 99 (and whether there are more).
     *
     * @param userId the user
     * @return the count and the marker
     */
    public ActivityUnreadResponse unreadOf(UUID userId) {
        Instant seenUpTo = seenUpTo(userId);
        Criteria criteria = Criteria.where("audienceUserIds").is(userId).and("actorUserId").ne(userId);
        if (seenUpTo != null) {
            criteria = criteria.and("occurredAt").gt(seenUpTo);
        }
        long count = mongoTemplate.count(new Query(criteria).limit(MAX_UNREAD + 1), Activity.class);
        return new ActivityUnreadResponse((int) Math.min(count, MAX_UNREAD), count > MAX_UNREAD, seenUpTo);
    }

    /**
     * Mark the feed seen up to a moment, never moving the marker back, and tell the user's other devices.
     *
     * @param userId the user
     * @param upTo the newest entry's time they saw, or null for now; later than now counts as now
     * @return the count left and the marker
     */
    public ActivityUnreadResponse markSeen(UUID userId, Instant upTo) {
        Instant now = Instant.now();
        Instant at = upTo == null || upTo.isAfter(now) ? now : upTo;
        Query query = new Query(Criteria.where("userId").is(userId));
        // The query's userId is written on insert.
        Update update = new Update().max("seenUpTo", at);
        try {
            mongoTemplate.upsert(query, update, ActivityRead.class);
        } catch (DuplicateKeyException e) {
            // Two first marks at once: the other inserted; this one applies to its document.
            mongoTemplate.updateFirst(query, update, ActivityRead.class);
        }
        ActivityUnreadResponse unread = unreadOf(userId);
        eventPublisher.publish(List.of(userId), ChatEventType.ACTIVITY_SEEN, null, unread);
        return unread;
    }

    private Instant seenUpTo(UUID userId) {
        ActivityRead read = mongoTemplate.findOne(new Query(Criteria.where("userId").is(userId)), ActivityRead.class);
        return read == null ? null : read.getSeenUpTo();
    }

    /**
     * Get a page of the caller's feed, newest first.
     *
     * @param userId the caller
     * @param groupId only this group's, or null
     * @param planId only this plan's, or null
     * @param filter the cursor and page size
     * @return a page of entries
     */
    public CursorPaginated<ActivityResponse> getFeed(UUID userId, UUID groupId, UUID planId,
                                                    CursorPaginationFilter filter) {
        Criteria criteria = Criteria.where("audienceUserIds").is(userId);
        if (groupId != null) {
            criteria = criteria.and("groupId").is(groupId);
        }
        if (planId != null) {
            criteria = criteria.and("planId").is(planId);
        }
        PageCursor cursor = PageCursor.decode(filter.getCursor(), 2);
        if (cursor != null) {
            Instant at = cursor.instantAt(0);
            String id = cursor.parts().get(1);
            if (!ObjectId.isValid(id)) {
                throw new InvalidFilterException("The cursor is not valid");
            }
            criteria = criteria.orOperator(Criteria.where("occurredAt").lt(at),
                    Criteria.where("occurredAt").is(at).and("_id").lt(new ObjectId(id)));
        }
        List<Activity> found = mongoTemplate.find(new Query(criteria)
                .with(Sort.by(Sort.Direction.DESC, "occurredAt", "_id")).limit(filter.getLimit() + 1), Activity.class);
        return CursorPaginated.of(found, filter.getLimit(),
                activity -> PageCursor.of(activity.getOccurredAt(), activity.getId().toHexString()),
                activities -> activities.stream().map(ActivityService::toResponse).toList());
    }

    private void record(ActivityType type, List<UUID> audience, UUID groupId, UUID planId, UUID actorUserId,
                        UUID targetId, Map<String, String> params, Instant occurredAt, String sourceEventId) {
        if (audience == null || audience.isEmpty()) {
            return;
        }
        Activity activity = new Activity();
        activity.setAudienceUserIds(new ArrayList<>(audience));
        activity.setGroupId(groupId);
        activity.setPlanId(planId);
        activity.setActorUserId(actorUserId);
        activity.setType(type);
        activity.setTargetId(targetId);
        activity.setParams(params);
        activity.setOccurredAt(occurredAt);
        activity.setSourceEventId(sourceEventId);
        try {
            Activity saved = mongoTemplate.insert(activity);
            announce(saved);
        } catch (DuplicateKeyException e) {
            log.info("Activity already recorded [sourceEventId={}]", sourceEventId);
        }
    }

    // Changes with the same key within the same 10-minute window are one entry, showing the latest: a voter's votes
    // on one trip, or a trip's plan changes by anyone (the entry names the latest to change it).
    private void recordCollapsed(TripActivityEvent event, ActivityType type, String key, Map<String, String> params,
                                 Instant at) {
        long window = at.toEpochMilli() / COLLAPSE_WINDOW.toMillis();
        String collapseKey = "%s:%d".formatted(key, window);
        Update update = new Update()
                .setOnInsert("audienceUserIds", event.travellerUserIds())
                .setOnInsert("groupId", event.groupId())
                .setOnInsert("planId", event.planId())
                .set("actorUserId", event.actorUserId())
                .setOnInsert("type", type)
                .setOnInsert("sourceEventId", "trip:" + event.eventId())
                .setOnInsert("createdAt", at)
                .set("targetId", event.targetId())
                .set("params", params)
                .set("occurredAt", at)
                .set("updatedAt", at)
                .inc("count", 1);
        try {
            Activity saved = mongoTemplate.findAndModify(new Query(Criteria.where("collapseKey").is(collapseKey)),
                    update.setOnInsert("collapseKey", collapseKey),
                    FindAndModifyOptions.options().upsert(true).returnNew(true), Activity.class);
            announce(saved);
        } catch (DuplicateKeyException e) {
            // Two first changes of a window racing: the other made the entry; this one's details come with the next.
            log.info("Collapsed activity already being recorded [collapseKey={}]", collapseKey);
        }
    }

    // The entry as clients show it, to each user who sees it; a collapsed vote comes again with the same ID.
    private void announce(Activity activity) {
        if (activity == null) {
            return;
        }
        eventPublisher.publish(activity.getAudienceUserIds(), ChatEventType.ACTIVITY_CREATED, null,
                toResponse(activity));
    }

    private static ActivityResponse toResponse(Activity activity) {
        return new ActivityResponse(activity.getId().toHexString(), activity.getType(), activity.getGroupId(),
                activity.getPlanId(), activity.getActorUserId(), activity.getTargetId(), activity.getParams(),
                activity.getCount(), activity.getOccurredAt());
    }
}
