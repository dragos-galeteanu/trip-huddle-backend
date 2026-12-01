package com.triphuddle.api.chat.api;

import com.triphuddle.amqp.destination.TripActivityEvent;
import com.triphuddle.amqp.destination.TripActivityType;
import com.triphuddle.amqp.destination.TripPlanChangedEvent;
import com.triphuddle.amqp.destination.TripPlanDeletedEvent;
import com.triphuddle.amqp.notification.SendPushRequest;
import com.triphuddle.api.chat.controller.PresenceController;
import com.triphuddle.api.chat.dto.ChatEvent;
import com.triphuddle.api.chat.dto.ChatEventType;
import com.triphuddle.api.chat.dto.PresencePayload;
import com.triphuddle.api.chat.dto.PresenceRequest;
import com.triphuddle.api.chat.messaging.TripEventListener;
import com.triphuddle.testsupport.security.Caller;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * CHT-9, trip changes reaching only their travellers; CHT-10, presence on a trip; CHT-11, pushes of trip comments.
 */
class TripsAndPresenceIT extends ChatApiSupport {

    @Autowired TripEventListener tripEvents;
    @Autowired PresenceController presence;

    static Instant at(int second) {
        return Instant.parse("2026-01-01T00:00:00Z").plusSeconds(second);
    }

    TripPlanChangedEvent groupPlan(UUID planId, UUID groupId, Instant changedAt) {
        return new TripPlanChangedEvent(planId, "GROUP", groupId, groupId, "Lisbon", LocalDate.of(2026, 5, 1),
                LocalDate.of(2026, 5, 3), List.of(), false, changedAt);
    }

    Map<String, Object> copy(UUID planId) {
        return jdbc.queryForMap("select * from chat_trip_plans where plan_id = ?", planId);
    }

    void view(UUID userId, String context, Boolean isViewing) {
        presence.presence(new PresenceRequest(context, isViewing), Caller.CUSTOMER.authentication(userId));
    }

    @Nested
    class Trips {

        @Test
        void a_trip_change_reaches_its_travellers_topics_only() {
            UUID ana = user();
            UUID bob = user();
            UUID cid = user();
            TripActivityEvent event = new TripActivityEvent(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                    null, ana, List.of(ana, bob), TripActivityType.ITINERARY_EDITED, null,
                    Map.of("dayNumber", "1", "version", "2"), Instant.now());

            tripEvents.onActivity(event);

            assertThat(broker.to(ana, ChatEventType.TRIP_UPDATED)).singleElement()
                    .satisfies(sent -> {
                        assertThat(sent.payload()).isEqualTo(event);
                        assertThat(sent.conversationId()).isNull();
                    });
            assertThat(broker.to(bob, ChatEventType.TRIP_UPDATED)).hasSize(1);
            assertThat(broker.to(cid, ChatEventType.TRIP_UPDATED)).isEmpty();
        }

        @Test
        void the_latest_change_wins_and_a_deleted_plan_stays_deleted() {
            UUID planId = UUID.randomUUID();
            UUID groupId = UUID.randomUUID();
            UUID otherGroup = UUID.randomUUID();

            tripEvents.onPlanChanged(groupPlan(planId, groupId, at(10)));
            tripEvents.onPlanChanged(groupPlan(planId, otherGroup, at(5)));
            tripEvents.onPlanChanged(groupPlan(planId, otherGroup, at(10)));
            assertThat(copy(planId)).containsEntry("group_id", groupId).containsEntry("owner_type", "GROUP");

            tripEvents.onPlanDeleted(new TripPlanDeletedEvent(planId, groupId, at(20)));
            tripEvents.onPlanDeleted(new TripPlanDeletedEvent(planId, groupId, at(30)));
            tripEvents.onPlanChanged(groupPlan(planId, otherGroup, at(40)));
            Map<String, Object> deleted = copy(planId);
            assertThat(deleted.get("deleted_at")).isNotNull();
            assertThat(deleted).containsEntry("group_id", groupId);
        }

        @Test
        void a_deletion_heard_before_the_plan_stops_the_late_creation() {
            UUID planId = UUID.randomUUID();

            tripEvents.onPlanDeleted(new TripPlanDeletedEvent(planId, null, at(20)));
            tripEvents.onPlanChanged(groupPlan(planId, UUID.randomUUID(), at(10)));

            Map<String, Object> tombstone = copy(planId);
            assertThat(tombstone.get("deleted_at")).isNotNull();
            assertThat(tombstone.get("owner_type")).isNull();
        }
    }

    /** CHT-11: a new comment on a group's trip buzzes the phones of its travellers who haven't muted the chat. */
    @Nested
    class Comment_pushes {

        TripActivityEvent comment(UUID groupId, UUID author, List<UUID> travellers, TripActivityType type) {
            return new TripActivityEvent(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), groupId, author,
                    travellers, type, UUID.randomUUID(), Map.of("itemId", UUID.randomUUID().toString(),
                    "dayNumber", "1", "planTitle", "Lisbon", "preview", "Go early"), Instant.now());
        }

        List<SendPushRequest> pushes() {
            return published.published().stream().map(p -> p.payload()).filter(SendPushRequest.class::isInstance)
                    .map(SendPushRequest.class::cast).toList();
        }

        @Test
        void the_push_skips_the_author_muted_and_blocking_members_and_anyone_outside_the_chat() throws Exception {
            UUID ana = user();
            UUID bob = user();
            UUID cid = user();
            UUID eve = user();
            UUID groupId = group(ana, bob, cid, eve);
            UUID chat = conversationOfGroup(groupId);
            call(put(CONVERSATIONS + "/" + chat + "/mute"), Caller.CUSTOMER, bob, Map.of("isMuted", true))
                    .andExpect(status().is2xxSuccessful());
            call(post(BLOCKS), Caller.CUSTOMER, cid, Map.of("userId", ana)).andExpect(status().is2xxSuccessful());
            published.reset();

            tripEvents.onActivity(comment(groupId, ana, List.of(ana, bob, cid, eve, UUID.randomUUID()),
                    TripActivityType.COMMENT_CREATED));

            assertThat(pushes()).singleElement().satisfies(push -> {
                assertThat(push.recipientUserIds()).containsExactly(eve);
                assertThat(push.title()).isEqualTo("Lisbon");
                assertThat(push.body()).isEqualTo("Go early");
                assertThat(push.data()).containsEntry("type", "TRIP_COMMENT").containsKeys("planId", "itineraryId",
                        "itemId", "commentId");
            });
        }

        @Test
        void other_changes_a_users_own_trip_and_a_group_without_a_chat_push_nothing() {
            UUID ana = user();
            UUID bob = user();
            UUID groupId = group(ana, bob);
            published.reset();

            tripEvents.onActivity(comment(groupId, ana, List.of(ana, bob), TripActivityType.ITINERARY_EDITED));
            tripEvents.onActivity(comment(null, ana, List.of(ana), TripActivityType.COMMENT_CREATED));
            tripEvents.onActivity(comment(UUID.randomUUID(), ana, List.of(ana, bob), TripActivityType.COMMENT_CREATED));
            tripEvents.onActivity(comment(groupId, ana, List.of(ana), TripActivityType.COMMENT_CREATED));

            assertThat(pushes()).isEmpty();
            assertThat(broker.to(bob, ChatEventType.TRIP_UPDATED)).hasSize(2);
        }
    }

    @Nested
    class Presence {

        UUID ana;
        UUID bob;
        UUID cid;
        String context;

        void tripOfGroup() {
            ana = user();
            bob = user();
            cid = user();
            UUID groupId = group(ana, bob, cid);
            UUID planId = UUID.randomUUID();
            tripEvents.onPlanChanged(groupPlan(planId, groupId, Instant.now().truncatedTo(ChronoUnit.MICROS)));
            context = "trip-plan:" + planId;
        }

        @Test
        void a_viewer_is_shown_to_the_other_members_for_45_seconds() {
            tripOfGroup();
            Instant before = Instant.now();

            view(ana, context, null);

            List<ChatEvent> toBob = broker.to(bob, ChatEventType.PRESENCE);
            assertThat(toBob).singleElement().satisfies(event -> {
                PresencePayload payload = (PresencePayload) event.payload();
                assertThat(payload.userId()).isEqualTo(ana);
                assertThat(payload.context()).isEqualTo(context);
                assertThat(payload.isViewing()).isTrue();
                assertThat(payload.expiresAt()).isBetween(before.plus(Duration.ofSeconds(45)),
                        Instant.now().plus(Duration.ofSeconds(45)));
            });
            assertThat(broker.to(cid, ChatEventType.PRESENCE)).hasSize(1);
            assertThat(broker.to(ana, ChatEventType.PRESENCE)).as("not to themselves").isEmpty();
        }

        @Test
        void heartbeats_within_ten_seconds_are_held_back_but_leaving_always_goes_through() {
            tripOfGroup();

            view(ana, context, true);
            view(ana, context, true);
            view(ana, context, false);
            view(ana, context, true);

            assertThat(broker.to(bob, ChatEventType.PRESENCE)).extracting(event -> (PresencePayload) event.payload())
                    .extracting(PresencePayload::isViewing).containsExactly(true, false, true);
        }

        @Test
        void a_block_either_way_keeps_presence_from_crossing() throws Exception {
            tripOfGroup();
            call(post(BLOCKS), Caller.CUSTOMER, bob, Map.of("userId", ana)).andExpect(status().is2xxSuccessful());

            view(ana, context, true);
            view(bob, context, true);

            assertThat(broker.to(bob, ChatEventType.PRESENCE)).isEmpty();
            assertThat(broker.to(ana, ChatEventType.PRESENCE)).isEmpty();
            assertThat(broker.to(cid, ChatEventType.PRESENCE)).hasSize(2);
        }

        @Test
        void outsiders_unknown_deleted_or_own_plans_and_malformed_contexts_tell_nobody() {
            tripOfGroup();
            UUID outsider = user();
            UUID ownPlan = UUID.randomUUID();
            tripEvents.onPlanChanged(new TripPlanChangedEvent(ownPlan, "USER", ana, null, "Solo", LocalDate.now(),
                    LocalDate.now(), List.of(ana), true, Instant.now()));
            UUID deletedPlan = UUID.fromString(context.substring("trip-plan:".length()));

            view(outsider, context, true);
            view(ana, "trip-plan:" + UUID.randomUUID(), true);
            view(ana, "trip-plan:" + ownPlan, true);
            view(ana, "trip-plan:not-a-uuid", true);
            view(ana, "place:" + UUID.randomUUID(), true);
            view(ana, null, true);
            presence.presence(null, Caller.CUSTOMER.authentication(ana));
            presence.presence(new PresenceRequest(context, true), null);
            tripEvents.onPlanDeleted(new TripPlanDeletedEvent(deletedPlan, null, Instant.now().plusSeconds(1)));
            view(ana, context, true);

            assertThat(broker.sent()).noneMatch(sent -> sent.event().type() == ChatEventType.PRESENCE);
        }
    }
}
