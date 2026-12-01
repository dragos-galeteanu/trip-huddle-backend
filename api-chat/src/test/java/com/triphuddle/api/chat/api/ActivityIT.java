package com.triphuddle.api.chat.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.triphuddle.amqp.destination.ItineraryFinishedEvent;
import com.triphuddle.amqp.destination.TripActivityEvent;
import com.triphuddle.amqp.destination.TripActivityType;
import com.triphuddle.amqp.destination.TripPlanChangedEvent;
import com.triphuddle.amqp.group.GroupMembershipCreatedEvent;
import com.triphuddle.amqp.user.UserDeletedEvent;
import com.triphuddle.api.chat.dto.ActivityResponse;
import com.triphuddle.api.chat.dto.ChatEventType;
import com.triphuddle.api.chat.entity.Activity;
import com.triphuddle.api.chat.entity.ActivityRead;
import com.triphuddle.api.chat.entity.ActivityType;
import com.triphuddle.api.chat.messaging.ItineraryEventListener;
import com.triphuddle.api.chat.messaging.TripEventListener;
import com.triphuddle.common.dto.PageCursor;
import com.triphuddle.testsupport.security.Caller;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.query.Query;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * CHT-13: the activity feed: what each source event records and for whom, redelivery, votes collapsed over 10
 * minutes, paging and filters, and deleted users. CHT-15: plan changes, deletions and itineraries started, plan
 * changes collapsed over 10 minutes, and entries naming what they concern. CHT-19: the bell's count of new
 * entries.
 */
class ActivityIT extends ChatApiSupport {

    static final String ACTIVITY = "/api/v1/chats/activity";

    @Autowired TripEventListener tripEvents;
    @Autowired ItineraryEventListener itineraryEvents;

    JsonNode feed(UUID user, String query) throws Exception {
        return body(call(get(ACTIVITY + query), Caller.CUSTOMER, user).andExpect(status().isOk()));
    }

    TripActivityEvent trip(UUID planId, UUID groupId, UUID actor, List<UUID> travellers, TripActivityType type,
                           Instant at, Map<String, String> params) {
        return new TripActivityEvent(UUID.randomUUID(), planId, UUID.randomUUID(), groupId, actor, travellers, type,
                UUID.randomUUID(), params, at);
    }

    @Test
    void each_source_records_its_entry_for_the_people_who_could_see_it_live_and_once() throws Exception {
        UUID ana = user();
        UUID bob = user();
        UUID outsider = user();
        UUID groupId = group(ana);
        UUID planId = UUID.randomUUID();
        Instant at = Instant.parse("2026-06-01T10:00:00Z");
        tripEvents.onPlanChanged(new TripPlanChangedEvent(planId, "GROUP", groupId, groupId, "Lisbon",
                LocalDate.of(2026, 7, 1), LocalDate.of(2026, 7, 3), List.of(ana), true, at));
        tripEvents.onPlanChanged(new TripPlanChangedEvent(planId, "GROUP", groupId, groupId, "Lisbon 2",
                LocalDate.of(2026, 7, 1), LocalDate.of(2026, 7, 3), List.of(ana), false, at.plusSeconds(1)));
        groupEvents.onMembershipCreated(new GroupMembershipCreatedEvent(UUID.randomUUID(), groupId, bob, "MEMBER"));
        ItineraryFinishedEvent ready = new ItineraryFinishedEvent(UUID.randomUUID(), planId, "Lisbon", "READY",
                List.of(ana, bob), ana, LocalDate.of(2026, 7, 1), 3, "https://app/trips/1");
        itineraryEvents.onFinished(ready);
        itineraryEvents.onFinished(ready);
        itineraryEvents.onFinished(new ItineraryFinishedEvent(UUID.randomUUID(), planId, "Lisbon", "FAILED",
                List.of(ana, bob), bob, LocalDate.of(2026, 7, 1), 3, "https://app/trips/1"));
        TripActivityEvent comment = trip(planId, groupId, bob, List.of(ana, bob), TripActivityType.COMMENT_CREATED,
                at.plusSeconds(60), Map.of("itemId", "i", "dayNumber", "1", "planTitle", "Lisbon", "preview", "Hi"));
        tripEvents.onActivity(comment);
        tripEvents.onActivity(comment);
        tripEvents.onActivity(trip(planId, groupId, null, List.of(ana, bob), TripActivityType.DAY_REWRITTEN,
                at.plusSeconds(120), Map.of("dayNumber", "2", "version", "1")));
        tripEvents.onActivity(trip(planId, groupId, ana, List.of(ana, bob), TripActivityType.PROPOSAL_APPLIED,
                at.plusSeconds(180), Map.of("dayNumber", "2", "proposalType", "REPLACE_DAY")));
        tripEvents.onActivity(trip(planId, groupId, ana, List.of(ana, bob), TripActivityType.ITINERARY_EDITED,
                at.plusSeconds(240), Map.of("dayNumber", "2")));

        JsonNode mine = feed(ana, "?limit=50").get("data");
        // Ana's own joining, as the group's first admin, and Bob's.
        assertThat(mine.findValuesAsText("type")).containsExactlyInAnyOrder("TRIP_CREATED", "MEMBER_JOINED",
                "MEMBER_JOINED", "ITINERARY_READY", "ITINERARY_FAILED", "COMMENT_CREATED", "DAY_REWRITTEN", "PROPOSAL_APPLIED");
        JsonNode created = find(mine, "TRIP_CREATED");
        assertThat(created.get("params").get("title").asText()).isEqualTo("Lisbon");
        assertThat(created.get("groupId").asText()).isEqualTo(groupId.toString());
        JsonNode readyEntry = find(mine, "ITINERARY_READY");
        assertThat(readyEntry.get("groupId").asText()).as("from the plan copy").isEqualTo(groupId.toString());
        assertThat(readyEntry.get("params").get("dayCount").asText()).isEqualTo("3");
        assertThat(mine.findValuesAsText("actorUserId")).contains(bob.toString());
        assertThat(find(mine, "COMMENT_CREATED").get("params").has("preview")).as("no comment text kept").isFalse();
        assertThat(find(mine, "DAY_REWRITTEN").get("actorUserId").isNull()).isTrue();

        assertThat(feed(bob, "").get("data").findValuesAsText("type")).as("joined after the trip was made")
                .doesNotContain("TRIP_CREATED").contains("MEMBER_JOINED", "COMMENT_CREATED");
        assertThat(feed(outsider, "").get("data")).isEmpty();
        assertThat(broker.to(bob, ChatEventType.ACTIVITY_CREATED)).hasSize(6);
    }

    @Test
    void a_voters_votes_on_a_trip_within_ten_minutes_are_one_entry_with_the_latest_counts() throws Exception {
        UUID ana = user();
        UUID bob = user();
        UUID planId = UUID.randomUUID();
        Instant windowStart = Instant.parse("2026-06-01T10:00:00Z");

        tripEvents.onActivity(trip(planId, null, ana, List.of(ana, bob), TripActivityType.VOTE_CHANGED,
                windowStart.plusSeconds(30), Map.of("targetType", "ITINERARY_ITEM", "up", "1", "down", "0")));
        tripEvents.onActivity(trip(planId, null, ana, List.of(ana, bob), TripActivityType.VOTE_CHANGED,
                windowStart.plusSeconds(500), Map.of("targetType", "ITINERARY_ITEM", "up", "2", "down", "0")));
        tripEvents.onActivity(trip(planId, null, bob, List.of(ana, bob), TripActivityType.VOTE_CHANGED,
                windowStart.plusSeconds(400), Map.of("targetType", "PLAN_PLACE", "up", "1", "down", "0")));
        tripEvents.onActivity(trip(planId, null, ana, List.of(ana, bob), TripActivityType.VOTE_CHANGED,
                windowStart.plusSeconds(700), Map.of("targetType", "ITINERARY_ITEM", "up", "3", "down", "0")));

        JsonNode votes = feed(bob, "").get("data");
        assertThat(votes).hasSize(3);
        JsonNode collapsed = votes.get(1);
        assertThat(collapsed.get("actorUserId").asText()).isEqualTo(ana.toString());
        assertThat(collapsed.get("count").asInt()).isEqualTo(2);
        assertThat(collapsed.get("params").get("up").asText()).isEqualTo("2");
        assertThat(votes.get(0).get("count").asInt()).as("the next window").isOne();
        List<ActivityResponse> live = broker.to(bob, ChatEventType.ACTIVITY_CREATED).stream()
                .map(event -> (ActivityResponse) event.payload()).toList();
        assertThat(live.get(0).id()).as("the collapsed entry comes again with its ID").isEqualTo(live.get(1).id());
    }

    @Test
    void plan_changes_collapse_per_trip_and_deletions_and_new_itineraries_are_entries_naming_what_they_concern()
            throws Exception {
        UUID ana = user();
        UUID bob = user();
        UUID planId = UUID.randomUUID();
        Instant windowStart = Instant.parse("2026-06-01T10:00:00Z");
        List<UUID> both = List.of(ana, bob);

        tripEvents.onActivity(trip(planId, null, ana, both, TripActivityType.PLAN_UPDATED, windowStart.plusSeconds(30),
                Map.of("title", "Lisbon", "startDate", "2026-07-01", "endDate", "2026-07-03", "placeIds", "p")));
        tripEvents.onActivity(trip(planId, null, bob, both, TripActivityType.PLAN_UPDATED, windowStart.plusSeconds(90),
                Map.of("title", "Lisbon and Porto", "startDate", "2026-07-01", "endDate", "2026-07-05",
                        "placeIds", "p,q")));
        tripEvents.onActivity(trip(planId, null, ana, both, TripActivityType.ITINERARY_STARTED,
                windowStart.plusSeconds(120), Map.of("planTitle", "Lisbon and Porto")));
        tripEvents.onActivity(trip(planId, null, bob, both, TripActivityType.VOTE_CHANGED, windowStart.plusSeconds(150),
                Map.of("targetType", "ITINERARY_ITEM", "up", "1", "down", "0", "itemTitle", "Serralves",
                        "planTitle", "Lisbon and Porto")));
        tripEvents.onActivity(trip(planId, null, ana, both, TripActivityType.PLAN_DELETED, windowStart.plusSeconds(180),
                Map.of("title", "Lisbon and Porto")));

        JsonNode entries = feed(bob, "").get("data");
        assertThat(entries.findValuesAsText("type")).containsExactly("PLAN_DELETED", "VOTE_CHANGED",
                "ITINERARY_STARTED", "PLAN_UPDATED");
        JsonNode updated = find(entries, "PLAN_UPDATED");
        assertThat(updated.get("count").asInt()).isEqualTo(2);
        assertThat(updated.get("actorUserId").asText()).as("the latest to change it").isEqualTo(bob.toString());
        assertThat(updated.get("params").get("title").asText()).isEqualTo("Lisbon and Porto");
        assertThat(updated.get("params").get("placeIds").asText()).isEqualTo("p,q");
        assertThat(find(entries, "VOTE_CHANGED").get("params").get("itemTitle").asText()).isEqualTo("Serralves");
        assertThat(find(entries, "ITINERARY_STARTED").get("params").get("planTitle").asText())
                .isEqualTo("Lisbon and Porto");
        assertThat(find(entries, "PLAN_DELETED").get("actorUserId").asText()).isEqualTo(ana.toString());
        assertThat(broker.to(bob, ChatEventType.TRIP_UPDATED)).as("each change reaches the travellers live")
                .hasSize(5);
    }

    @Test
    void the_bell_counts_what_others_did_since_the_marker_which_only_moves_forward() throws Exception {
        UUID ana = user();
        UUID bob = user();
        UUID planId = UUID.randomUUID();
        Instant start = Instant.parse("2026-06-01T10:00:00Z");
        List<UUID> both = List.of(ana, bob);
        for (int minute = 0; minute < 3; minute++) {
            tripEvents.onActivity(trip(planId, null, ana, both, TripActivityType.COMMENT_CREATED,
                    start.plusSeconds(minute * 60L), Map.of("dayNumber", "1")));
        }
        tripEvents.onActivity(trip(planId, null, bob, both, TripActivityType.COMMENT_CREATED, start.plusSeconds(240),
                Map.of("dayNumber", "1")));
        String unread = ACTIVITY + "/unread-count";
        String seen = ACTIVITY + "/seen";

        JsonNode fresh = body(call(get(unread), Caller.CUSTOMER, bob).andExpect(status().isOk()));
        assertThat(fresh.get("count").asInt()).as("not his own").isEqualTo(3);
        assertThat(fresh.get("seenUpTo").isNull()).isTrue();

        JsonNode marked = body(call(put(seen), Caller.CUSTOMER, bob, Map.of("upTo", start.plusSeconds(60)))
                .andExpect(status().isOk()));
        assertThat(marked.get("count").asInt()).isEqualTo(1);
        assertThat(broker.to(bob, ChatEventType.ACTIVITY_SEEN)).as("for his other devices").hasSize(1);
        call(put(seen), Caller.CUSTOMER, bob, Map.of("upTo", start)).andExpect(status().isOk());
        JsonNode notBack = body(call(get(unread), Caller.CUSTOMER, bob));
        assertThat(notBack.get("count").asInt()).as("the marker never moves back").isEqualTo(1);
        assertThat(Instant.parse(notBack.get("seenUpTo").asText())).isEqualTo(start.plusSeconds(60));

        call(put(seen), Caller.CUSTOMER, bob).andExpect(status().isOk());
        assertThat(body(call(get(unread), Caller.CUSTOMER, bob)).get("count").asInt()).isZero();
        assertThat(body(call(get(unread), Caller.CUSTOMER, ana)).get("count").asInt()).as("each their own").isOne();
        call(get(unread), Caller.ANONYMOUS, bob).andExpect(status().isUnauthorized());

        userEvents.onUserDeleted(new UserDeletedEvent(bob));
        assertThat(mongo.count(new Query(), ActivityRead.class)).as("a deleted user's marker goes").isZero();
    }

    @Test
    void past_99_the_bell_says_there_are_more() throws Exception {
        UUID ana = user();
        UUID bob = user();
        List<Activity> many = new ArrayList<>();
        for (int i = 0; i < 120; i++) {
            Activity activity = new Activity();
            activity.setAudienceUserIds(List.of(ana, bob));
            activity.setActorUserId(ana);
            activity.setType(ActivityType.COMMENT_CREATED);
            activity.setParams(Map.of());
            activity.setOccurredAt(Instant.parse("2026-06-01T10:00:00Z").plusSeconds(i));
            activity.setSourceEventId("bulk:" + i);
            many.add(activity);
        }
        mongo.insertAll(many);

        JsonNode unread = body(call(get(ACTIVITY + "/unread-count"), Caller.CUSTOMER, bob));

        assertThat(unread.get("count").asInt()).isEqualTo(99);
        assertThat(unread.get("hasMore").asBoolean()).isTrue();
    }

    @Test
    void the_feed_pages_newest_first_filters_by_group_and_plan_and_needs_a_token() throws Exception {
        UUID ana = user();
        UUID groupA = UUID.randomUUID();
        UUID planA = UUID.randomUUID();
        UUID planB = UUID.randomUUID();
        Instant at = Instant.parse("2026-06-01T10:00:00Z");
        for (int i = 0; i < 3; i++) {
            tripEvents.onActivity(trip(planA, groupA, null, List.of(ana), TripActivityType.DAY_REWRITTEN,
                    at.plusSeconds(i), Map.of("dayNumber", String.valueOf(i + 1))));
        }
        tripEvents.onActivity(trip(planB, null, null, List.of(ana), TripActivityType.DAY_REWRITTEN, at,
                Map.of("dayNumber", "9")));

        JsonNode first = feed(ana, "?planId=" + planA + "&limit=2");
        assertThat(first.get("data").findValuesAsText("dayNumber")).containsExactly("3", "2");
        JsonNode second = feed(ana, "?planId=" + planA + "&limit=2&cursor=" + first.get("nextCursor").asText());
        assertThat(second.get("data").findValuesAsText("dayNumber")).containsExactly("1");
        assertThat(second.get("hasMore").asBoolean()).isFalse();
        assertThat(feed(ana, "?groupId=" + groupA).get("data")).hasSize(3);
        assertThat(feed(ana, "").get("data")).hasSize(4);

        String badCursor = PageCursor.of(at, "not-an-id").encode();
        call(get(ACTIVITY + "?cursor=" + badCursor), Caller.CUSTOMER, ana).andExpect(status().isBadRequest());
        mvc.perform(get(ACTIVITY)).andExpect(status().isUnauthorized());
    }

    @Test
    void a_deleted_users_doings_leave_every_feed_and_their_own_feed_goes() throws Exception {
        UUID ana = user();
        UUID bob = user();
        UUID planId = UUID.randomUUID();
        Instant at = Instant.parse("2026-06-01T10:00:00Z");
        tripEvents.onActivity(trip(planId, null, ana, List.of(ana, bob), TripActivityType.COMMENT_CREATED, at,
                Map.of("itemId", "i")));
        tripEvents.onActivity(trip(planId, null, bob, List.of(ana, bob), TripActivityType.COMMENT_CREATED,
                at.plusSeconds(1), Map.of("itemId", "j")));

        userEvents.onUserDeleted(new UserDeletedEvent(ana));

        assertThat(feed(bob, "").get("data")).singleElement()
                .satisfies(entry -> assertThat(entry.get("actorUserId").asText()).isEqualTo(bob.toString()));
        assertThat(feed(ana, "").get("data")).isEmpty();
    }

    private static JsonNode find(JsonNode entries, String type) {
        for (JsonNode entry : entries) {
            if (type.equals(entry.get("type").asText())) {
                return entry;
            }
        }
        throw new AssertionError("No " + type);
    }
}
