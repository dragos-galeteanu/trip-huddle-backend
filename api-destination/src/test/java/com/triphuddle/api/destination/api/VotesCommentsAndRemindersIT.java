package com.triphuddle.api.destination.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.triphuddle.amqp.destination.TravelDocumentsReminderRequestedContract;
import com.triphuddle.amqp.destination.TravelDocumentsReminderRequestedEvent;
import com.triphuddle.amqp.destination.TripActivityEvent;
import com.triphuddle.amqp.destination.TripActivityType;
import com.triphuddle.amqp.license.LicenseTarget;
import com.triphuddle.amqp.notification.SendPushRequest;
import com.triphuddle.amqp.user.UserDeletedEvent;
import com.triphuddle.amqp.user.UserTravelDocumentsUpdatedEvent;
import com.triphuddle.api.destination.messaging.UserEventListener;
import com.triphuddle.testsupport.security.Caller;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayNameGeneration;
import org.junit.jupiter.api.DisplayNameGenerator;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * DST-13, votes; DST-14, comments on itinerary items; DST-15, reminders to enter travel documents. All on a group's
 * trip to Lisbon: an admin, two members, and someone from outside.
 */
@DisplayNameGeneration(DisplayNameGenerator.ReplaceUnderscores.class)
class VotesCommentsAndRemindersIT extends TripApiSupport {

    static final String DESTINATIONS = "/api/v1/destinations";

    @Autowired UserEventListener userEvents;

    UUID groupId;
    UUID admin;
    UUID ana;
    UUID bob;
    UUID outsider;
    UUID plan;
    UUID itinerary;
    // Day 1's items: the museum, the fort (its hidden place dropped) and the fado (no place).
    List<String> dayOne;

    @BeforeEach
    void aGroupTripWithAnItinerary() throws Exception {
        groupId = UUID.randomUUID();
        license(LicenseTarget.GROUP, groupId, Map.of(ACCESS, "true", QUOTA, "2"),
                Instant.now().plus(Duration.ofDays(30)));
        admin = UUID.randomUUID();
        ana = UUID.randomUUID();
        bob = UUID.randomUUID();
        outsider = planner(Map.of(ACCESS, "true"));
        member(groupId, admin, "ADMIN");
        member(groupId, ana, "MEMBER");
        member(groupId, bob, "MEMBER");
        Map<String, Object> request = planRequest(2);
        request.put("groupId", groupId);
        plan = plan(admin, request);
        itinerary = idOf(generate(plan, admin));
        answer(lastRequested(), itineraryAnswer(2));
        dayOne = itemIds(itinerary(itinerary, admin), 0);
        published.reset();
    }

    static List<String> itemIds(JsonNode itinerary, int day) {
        List<String> ids = new ArrayList<>();
        itinerary.get("days").get(day).get("items").forEach(item -> ids.add(item.get("id").asText()));
        return ids;
    }

    static JsonNode item(JsonNode itinerary, String itemId) {
        for (JsonNode day : itinerary.get("days")) {
            for (JsonNode item : day.get("items")) {
                if (item.get("id").asText().equals(itemId)) {
                    return item;
                }
            }
        }
        throw new AssertionError("No item " + itemId);
    }

    List<TripActivityEvent> activities(TripActivityType type) {
        return published.published().stream().map(p -> p.payload()).filter(TripActivityEvent.class::isInstance)
                .map(TripActivityEvent.class::cast).filter(event -> event.type() == type).toList();
    }

    ResultActions vote(UUID user, String targetType, Object targetId, int value) throws Exception {
        return call(put(PLANS + "/" + plan + "/votes"), Caller.CUSTOMER, user,
                Map.of("targetType", targetType, "targetId", targetId, "value", value));
    }

    @Nested
    class Votes {

        @Test
        void a_traveller_votes_changes_their_mind_and_everyone_sees_the_counts_and_their_own_vote() throws Exception {
            String museumItem = dayOne.get(0);

            vote(ana, "ITINERARY_ITEM", museumItem, 1).andExpect(status().isOk())
                    .andExpect(jsonPath("$.votes.up").value(1)).andExpect(jsonPath("$.votes.mine").value(1));
            vote(ana, "ITINERARY_ITEM", museumItem, 1).andExpect(status().isOk());
            assertThat(activities(TripActivityType.VOTE_CHANGED)).as("the same vote again changes nothing")
                    .hasSize(1);
            vote(bob, "ITINERARY_ITEM", museumItem, 1);
            vote(ana, "ITINERARY_ITEM", museumItem, -1).andExpect(jsonPath("$.votes.up").value(1))
                    .andExpect(jsonPath("$.votes.down").value(1)).andExpect(jsonPath("$.votes.mine").value(-1));

            TripActivityEvent changed = activities(TripActivityType.VOTE_CHANGED).get(2);
            assertThat(changed.actorUserId()).isEqualTo(ana);
            assertThat(changed.itineraryId()).isEqualTo(itinerary);
            assertThat(changed.targetId()).hasToString(museumItem);
            assertThat(changed.params()).containsEntry("targetType", "ITINERARY_ITEM").containsEntry("up", "1")
                    .containsEntry("down", "1").containsEntry("itemTitle", "Tiles")
                    .containsEntry("planTitle", "Lisbon long weekend");
            JsonNode votes = item(itinerary(itinerary, bob), museumItem).get("votes");
            assertThat(votes.get("mine").asInt()).isEqualTo(1);
            assertThat(votes.get("voterIds")).hasSize(2);
            assertThat(votes.get("voterIds").get(0).asText()).as("the latest voter first").isEqualTo(ana.toString());
            assertThat(item(itinerary(itinerary, admin), dayOne.get(1)).get("votes").get("up").asInt()).isZero();
        }

        @Test
        void a_destination_of_the_plan_can_be_voted_on_but_nothing_outside_it_nor_an_unknown_proposal() throws Exception {
            vote(ana, "PLAN_PLACE", lisbon, 1).andExpect(status().isOk()).andExpect(jsonPath("$.votes.up").value(1));
            vote(ana, "PLAN_PLACE", museum, 1).andExpect(status().isUnprocessableEntity());
            vote(ana, "ITINERARY_ITEM", UUID.randomUUID(), 1).andExpect(status().isUnprocessableEntity());
            vote(ana, "PROPOSAL", UUID.randomUUID(), 1).andExpect(status().isUnprocessableEntity());
            vote(ana, "ITINERARY_ITEM", dayOne.get(0), 0).andExpect(status().isUnprocessableEntity());

            assertThat(activities(TripActivityType.VOTE_CHANGED)).singleElement()
                    .satisfies(event -> assertThat(event.params()).as("the destination's name")
                            .containsEntry("itemTitle", "Lisbon"));
            JsonNode summary = body(call(get(PLANS + "/" + plan + "/votes/summary"), Caller.CUSTOMER, bob)
                    .andExpect(status().isOk()));
            assertThat(summary).singleElement().satisfies(entry -> {
                assertThat(entry.get("targetType").asText()).isEqualTo("PLAN_PLACE");
                assertThat(entry.get("targetId").asText()).isEqualTo(lisbon.toString());
                assertThat(entry.get("votes").get("mine").asInt()).isZero();
            });
        }

        @Test
        void only_travellers_vote_and_staff_only_read() throws Exception {
            vote(outsider, "ITINERARY_ITEM", dayOne.get(0), 1).andExpect(status().isForbidden());
            call(put(PLANS + "/" + plan + "/votes"), Caller.ADMIN, UUID.randomUUID(),
                    Map.of("targetType", "ITINERARY_ITEM", "targetId", dayOne.get(0), "value", 1))
                    .andExpect(status().isForbidden());
            call(get(PLANS + "/" + plan + "/votes/summary"), Caller.INSPECTOR, UUID.randomUUID())
                    .andExpect(status().isOk());
            call(get(PLANS + "/" + plan + "/votes/summary"), Caller.CUSTOMER, outsider)
                    .andExpect(status().isForbidden());
        }

        @Test
        void a_vote_taken_back_is_gone_and_taking_it_back_again_changes_nothing() throws Exception {
            vote(ana, "ITINERARY_ITEM", dayOne.get(0), 1);
            String unvote = PLANS + "/" + plan + "/votes?targetType=ITINERARY_ITEM&targetId=" + dayOne.get(0);

            call(delete(unvote), Caller.CUSTOMER, ana).andExpect(status().isNoContent());
            call(delete(unvote), Caller.CUSTOMER, ana).andExpect(status().isNoContent());

            assertThat(body(call(get(PLANS + "/" + plan + "/votes/summary"), Caller.CUSTOMER, ana))).isEmpty();
            assertThat(activities(TripActivityType.VOTE_CHANGED)).hasSize(2);
        }

        @Test
        void two_first_votes_at_once_end_as_one() throws Exception {
            ExecutorService pool = Executors.newFixedThreadPool(4);
            try {
                List<Callable<Integer>> votes = new ArrayList<>();
                for (int i = 0; i < 4; i++) {
                    votes.add(() -> vote(ana, "ITINERARY_ITEM", dayOne.get(0), 1).andReturn().getResponse()
                            .getStatus());
                }
                for (Future<Integer> result : pool.invokeAll(votes)) {
                    assertThat(result.get()).isEqualTo(200);
                }
            } finally {
                pool.shutdown();
            }

            assertThat(jdbc.queryForObject("select count(*) from destination_votes where target_id = ?::uuid"
                    + " and deleted_at is null", Integer.class, dayOne.get(0))).isOne();
        }

        @Test
        void votes_follow_their_place_when_a_day_is_rewritten_and_go_with_a_removed_stop() throws Exception {
            vote(ana, "ITINERARY_ITEM", dayOne.get(0), 1);
            vote(bob, "ITINERARY_ITEM", dayOne.get(0), -1);
            vote(ana, "ITINERARY_ITEM", dayOne.get(2), 1);

            call(post(ITINERARIES + "/" + itinerary + "/days/1/regenerate"), Caller.CUSTOMER, ana);
            answer(lastRequested(), """
                    {"dayNumber": 1, "title": "Slow", "items": [
                      {"timeOfDay": "AFTERNOON", "title": "Tiles, slowly", "placeId": "%s"},
                      {"timeOfDay": "EVENING", "title": "Dinner"}]}""".formatted(museum));

            JsonNode rewritten = itinerary(itinerary, ana);
            List<String> newDay = itemIds(rewritten, 0);
            JsonNode tiles = item(rewritten, newDay.get(0));
            assertThat(tiles.get("votes").get("up").asInt()).isOne();
            assertThat(tiles.get("votes").get("down").asInt()).isOne();
            assertThat(tiles.get("votes").get("mine").asInt()).isOne();
            assertThat(item(rewritten, newDay.get(1)).get("votes").get("up").asInt()).as("the fado's vote is gone")
                    .isZero();

            call(delete(ITINERARIES + "/" + itinerary + "/items/" + newDay.get(0)), Caller.CUSTOMER, bob);
            assertThat(body(call(get(PLANS + "/" + plan + "/votes/summary"), Caller.CUSTOMER, ana))).isEmpty();
        }

        @Test
        void a_deleted_users_votes_are_deleted() throws Exception {
            vote(ana, "ITINERARY_ITEM", dayOne.get(0), 1);
            vote(bob, "ITINERARY_ITEM", dayOne.get(0), 1);

            userEvents.onUserDeleted(new UserDeletedEvent(ana));

            assertThat(jdbc.queryForObject("select count(*) from destination_votes where user_id = ?", Integer.class,
                    ana)).isZero();
            assertThat(item(itinerary(itinerary, bob), dayOne.get(0)).get("votes").get("up").asInt()).isOne();
        }

        @Test
        void what_a_traveller_hasnt_voted_on_lists_the_latest_ready_itinerary_of_each_upcoming_trip()
                throws Exception {
            for (String itemId : dayOne) {
                vote(ana, "ITINERARY_ITEM", itemId, 1);
            }

            JsonNode pending = body(call(get(DESTINATIONS + "/me/votes/pending?groupId=" + groupId), Caller.CUSTOMER,
                    ana).andExpect(status().isOk()));
            assertThat(pending).singleElement().satisfies(entry -> {
                assertThat(entry.get("planId").asText()).isEqualTo(plan.toString());
                assertThat(entry.get("itineraryId").asText()).isEqualTo(itinerary.toString());
                assertThat(entry.get("itemIds")).hasSize(itemIds(itinerary(itinerary, ana), 1).size());
            });
            assertThat(body(call(get(DESTINATIONS + "/me/votes/pending"), Caller.CUSTOMER, outsider)
                    .andExpect(status().isOk()))).as("no trips of their own").isEmpty();
            call(get(DESTINATIONS + "/me/votes/pending?groupId=" + groupId), Caller.CUSTOMER, outsider)
                    .andExpect(status().isForbidden());

            // Past the trip, which ends on day 11, but within the group's license.
            clock.advance(Duration.ofDays(13));
            assertThat(body(call(get(DESTINATIONS + "/me/votes/pending?groupId=" + groupId), Caller.CUSTOMER,
                    ana))).as("the trip is over").isEmpty();
        }
    }

    @Nested
    class Comments {

        String comments(String itemId) {
            return ITINERARIES + "/" + itinerary + "/items/" + itemId + "/comments";
        }

        ResultActions comment(UUID user, String itemId, String body, String parentId) throws Exception {
            Map<String, Object> request = new HashMap<>();
            request.put("body", body);
            if (parentId != null) {
                request.put("parentId", parentId);
            }
            return call(post(comments(itemId)), Caller.CUSTOMER, user, request);
        }

        String commentId(UUID user, String itemId, String body) throws Exception {
            return body(comment(user, itemId, body, null).andExpect(status().isCreated())).get("id").asText();
        }

        @Test
        void travellers_comment_and_reply_one_level_deep_and_read_the_thread_oldest_first_in_pages()
                throws Exception {
            String first = commentId(ana, dayOne.get(0), "  Go early, it gets busy  ");
            comment(bob, dayOne.get(0), "Agreed", first).andExpect(status().isCreated())
                    .andExpect(jsonPath("$.parentId").value(first)).andExpect(jsonPath("$.dayNumber").value(1));
            String reply = body(comment(admin, dayOne.get(0), "Booked", first)).get("id").asText();

            comment(ana, dayOne.get(0), "Too deep", reply).andExpect(status().isUnprocessableEntity());
            comment(ana, dayOne.get(1), "Elsewhere", first).andExpect(status().isUnprocessableEntity());
            comment(ana, dayOne.get(0), " ", null).andExpect(status().isBadRequest());
            comment(ana, dayOne.get(0), "x".repeat(2001), null).andExpect(status().isBadRequest());
            comment(outsider, dayOne.get(0), "Hi", null).andExpect(status().isForbidden());
            comment(ana, UUID.randomUUID().toString(), "Nowhere", null).andExpect(status().isNotFound());

            JsonNode page = body(call(get(comments(dayOne.get(0)) + "?limit=2"), Caller.CUSTOMER, bob)
                    .andExpect(status().isOk()));
            assertThat(page.get("data")).hasSize(2);
            assertThat(page.get("data").get(0).get("body").asText()).isEqualTo("Go early, it gets busy");
            JsonNode next = body(call(get(comments(dayOne.get(0)) + "?limit=2&cursor="
                    + page.get("nextCursor").asText()), Caller.CUSTOMER, bob));
            assertThat(next.get("data")).singleElement()
                    .satisfies(last -> assertThat(last.get("id").asText()).isEqualTo(reply));
            assertThat(item(itinerary(itinerary, ana), dayOne.get(0)).get("commentCount").asInt()).isEqualTo(3);

            TripActivityEvent created = activities(TripActivityType.COMMENT_CREATED).get(0);
            assertThat(created.actorUserId()).isEqualTo(ana);
            assertThat(created.params()).containsEntry("itemId", dayOne.get(0)).containsEntry("dayNumber", "1")
                    .containsEntry("planTitle", "Lisbon long weekend").containsEntry("itemTitle", "Tiles")
                    .containsEntry("preview", "Go early, it gets busy");
            call(get(comments(dayOne.get(0))), Caller.SUPPORT, UUID.randomUUID()).andExpect(status().isOk());
        }

        @Test
        void the_author_edits_and_the_author_a_group_admin_or_staff_delete_leaving_the_thread_whole()
                throws Exception {
            String mine = commentId(ana, dayOne.get(0), "Bring cash");

            call(patch(DESTINATIONS + "/itinerary-comments/" + mine), Caller.CUSTOMER, bob, Map.of("body", "No"))
                    .andExpect(status().isForbidden());
            call(patch(DESTINATIONS + "/itinerary-comments/" + mine), Caller.CUSTOMER, ana,
                    Map.of("body", "Bring cash and water")).andExpect(status().isOk())
                    .andExpect(jsonPath("$.body").value("Bring cash and water"))
                    .andExpect(jsonPath("$.editedAt").isNotEmpty());
            call(delete(DESTINATIONS + "/itinerary-comments/" + mine), Caller.CUSTOMER, bob)
                    .andExpect(status().isForbidden());
            call(delete(DESTINATIONS + "/itinerary-comments/" + mine), Caller.CUSTOMER, admin)
                    .andExpect(status().isNoContent());
            String other = commentId(bob, dayOne.get(0), "Hmm");
            call(delete(DESTINATIONS + "/itinerary-comments/" + other), Caller.CUSTOMER, bob)
                    .andExpect(status().isNoContent());
            String third = commentId(bob, dayOne.get(0), "Again");
            call(delete(DESTINATIONS + "/itinerary-comments/" + third), Caller.SUPPORT, UUID.randomUUID())
                    .andExpect(status().isNoContent());

            JsonNode thread = body(call(get(comments(dayOne.get(0))), Caller.CUSTOMER, ana)).get("data");
            assertThat(thread).hasSize(3).allSatisfy(comment -> {
                assertThat(comment.get("isDeleted").asBoolean()).isTrue();
                assertThat(comment.get("body").isNull()).isTrue();
            });
            assertThat(item(itinerary(itinerary, ana), dayOne.get(0)).get("commentCount").asInt()).isZero();
            assertThat(activities(TripActivityType.COMMENT_UPDATED)).hasSize(1);
            assertThat(activities(TripActivityType.COMMENT_DELETED)).hasSize(3);
            call(patch(DESTINATIONS + "/itinerary-comments/" + mine), Caller.CUSTOMER, ana, Map.of("body", "Back"))
                    .andExpect(status().isForbidden());
        }

        @Test
        void three_reports_hide_a_comment_until_staff_keep_or_hide_it() throws Exception {
            String rude = commentId(ana, dayOne.get(0), "Rude");
            UUID carol = UUID.randomUUID();
            member(groupId, carol, "MEMBER");
            String report = DESTINATIONS + "/itinerary-comments/" + rude + "/report";

            call(post(report), Caller.CUSTOMER, ana, Map.of("reason", "Mine"))
                    .andExpect(status().isUnprocessableEntity());
            call(post(report), Caller.CUSTOMER, outsider, Map.of("reason", "x")).andExpect(status().isForbidden());
            String reportId = body(call(post(report), Caller.CUSTOMER, bob, Map.of("reason", " Rude ")))
                    .get("id").asText();
            call(post(report), Caller.CUSTOMER, bob, Map.of("reason", "Again"))
                    .andExpect(status().isUnprocessableEntity());
            call(post(report), Caller.CUSTOMER, admin, Map.of("reason", "Rude"));
            call(post(report), Caller.CUSTOMER, carol, Map.of("reason", "Rude")).andExpect(status().isCreated());

            JsonNode hidden = body(call(get(comments(dayOne.get(0))), Caller.CUSTOMER, bob)).get("data").get(0);
            assertThat(hidden.get("isHidden").asBoolean()).isTrue();
            assertThat(hidden.get("body").isNull()).isTrue();
            assertThat(hidden.get("hiddenReason").isNull()).isTrue();
            JsonNode forStaff = body(call(get(comments(dayOne.get(0))), Caller.SUPPORT, UUID.randomUUID()))
                    .get("data").get(0);
            assertThat(forStaff.get("body").asText()).isEqualTo("Rude");
            assertThat(forStaff.get("hiddenReason").asText()).contains("reports");
            call(post(report), Caller.CUSTOMER, UUID.randomUUID(), Map.of("reason", "x"))
                    .andExpect(status().isForbidden());

            JsonNode open = body(call(get(DESTINATIONS + "/itinerary-comment-reports"), Caller.SUPPORT,
                    UUID.randomUUID()).andExpect(status().isOk())).get("data");
            assertThat(open).hasSize(3);
            call(get(DESTINATIONS + "/itinerary-comment-reports"), Caller.CUSTOMER, bob)
                    .andExpect(status().isForbidden());
            call(post(DESTINATIONS + "/itinerary-comment-reports/" + reportId + "/resolve?isHiding=false"),
                    Caller.ADMIN, UUID.randomUUID()).andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("KEPT"));

            JsonNode kept = body(call(get(comments(dayOne.get(0))), Caller.CUSTOMER, bob)).get("data").get(0);
            assertThat(kept.get("isHidden").asBoolean()).isFalse();
            assertThat(kept.get("body").asText()).isEqualTo("Rude");
            assertThat(body(call(get(DESTINATIONS + "/itinerary-comment-reports?isOpen=false"), Caller.SUPPORT,
                    UUID.randomUUID())).get("data")).hasSize(3);

            call(post(report), Caller.CUSTOMER, carol, Map.of("reason", "Still"))
                    .andExpect(status().isUnprocessableEntity());
            UUID dan = UUID.randomUUID();
            member(groupId, dan, "MEMBER");
            String again = body(call(post(report), Caller.CUSTOMER, dan, Map.of("reason", "Rude")))
                    .get("id").asText();
            call(post(DESTINATIONS + "/itinerary-comment-reports/" + again + "/resolve?isHiding=true"),
                    Caller.ADMIN, UUID.randomUUID()).andExpect(jsonPath("$.comment.isHidden").value(true));
        }

        @Test
        void comments_follow_their_place_across_a_rewrite_wait_on_the_day_when_it_leaves_and_return_with_it()
                throws Exception {
            String onMuseum = commentId(ana, dayOne.get(0), "Tiles!");
            String onFado = commentId(bob, dayOne.get(2), "Fado?");

            call(post(ITINERARIES + "/" + itinerary + "/days/1/regenerate"), Caller.CUSTOMER, ana);
            answer(lastRequested(), """
                    {"dayNumber": 1, "title": "Slow", "items": [
                      {"timeOfDay": "AFTERNOON", "title": "Tiles, slowly", "placeId": "%s"}]}""".formatted(museum));
            String newTiles = itemIds(itinerary(itinerary, ana), 0).get(0);

            JsonNode moved = body(call(get(comments(newTiles)), Caller.CUSTOMER, ana)).get("data");
            assertThat(moved).singleElement().satisfies(c -> assertThat(c.get("id").asText()).isEqualTo(onMuseum));
            JsonNode day = body(call(get(ITINERARIES + "/" + itinerary + "/comments?dayNumber=1"), Caller.CUSTOMER,
                    ana).andExpect(status().isOk())).get("data");
            assertThat(day).hasSize(2);
            assertThat(day.get(1).get("id").asText()).isEqualTo(onFado);
            assertThat(day.get(1).get("itemId").isNull()).as("the fado left the day").isTrue();

            call(delete(ITINERARIES + "/" + itinerary + "/items/" + newTiles), Caller.CUSTOMER, ana);
            assertThat(body(call(get(ITINERARIES + "/" + itinerary + "/comments"), Caller.CUSTOMER, ana)).get("data"))
                    .allSatisfy(c -> assertThat(c.get("itemId").isNull()).isTrue());

            JsonNode readded = body(call(post(ITINERARIES + "/" + itinerary + "/days/1/items"), Caller.CUSTOMER, bob,
                    Map.of("timeOfDay", "MORNING", "title", "Tiles after all", "placeId", museum)));
            String back = itemIds(readded, 0).get(0);
            assertThat(item(readded, back).get("commentCount").asInt()).isOne();
            assertThat(body(call(get(comments(back)), Caller.CUSTOMER, ana)).get("data")).singleElement()
                    .satisfies(c -> assertThat(c.get("id").asText()).isEqualTo(onMuseum));
            assertThat(body(call(get(ITINERARIES + "/" + itinerary + "/comments?dayNumber=2"), Caller.CUSTOMER, ana))
                    .get("data")).isEmpty();
        }

        @Test
        void a_deleted_users_comments_lose_their_text_and_author_but_keep_their_place() throws Exception {
            String gone = commentId(ana, dayOne.get(0), "Personal note");
            comment(bob, dayOne.get(0), "Reply", gone).andExpect(status().isCreated());

            userEvents.onUserDeleted(new UserDeletedEvent(ana));

            JsonNode thread = body(call(get(comments(dayOne.get(0))), Caller.CUSTOMER, bob)).get("data");
            assertThat(thread).hasSize(2);
            assertThat(thread.get(0).get("authorId").isNull()).isTrue();
            assertThat(thread.get(0).get("isDeleted").asBoolean()).isTrue();
            assertThat(jdbc.queryForObject("select body from destination_itinerary_comments where id = ?::uuid",
                    String.class, gone)).isEmpty();
            assertThat(thread.get(1).get("body").asText()).isEqualTo("Reply");
        }
    }

    @Nested
    class Reminders {

        String reminders() {
            return PLANS + "/" + plan + "/visas/reminders";
        }

        @Test
        void a_group_admin_reminds_a_member_without_documents_once_a_day() throws Exception {
            call(post(reminders()), Caller.CUSTOMER, admin, Map.of("userId", ana)).andExpect(status().isAccepted());

            assertThat(published.published()).anySatisfy(sent -> {
                assertThat(sent.routingKey()).isEqualTo(
                        TravelDocumentsReminderRequestedContract.TRAVEL_DOCUMENTS_REMINDER_REQUESTED_QUEUE_NAME);
                TravelDocumentsReminderRequestedEvent event = (TravelDocumentsReminderRequestedEvent) sent.payload();
                assertThat(event.userId()).isEqualTo(ana);
                assertThat(event.requestedByUserId()).isEqualTo(admin);
                assertThat(event.planTitle()).isEqualTo("Lisbon long weekend");
                assertThat(event.planUrl()).contains(plan.toString());
            });
            assertThat(published.published()).anySatisfy(sent -> assertThat(sent.payload())
                    .isInstanceOfSatisfying(SendPushRequest.class, push -> {
                        assertThat(push.recipientUserIds()).containsExactly(ana);
                        assertThat(push.data()).containsEntry("type", "TRAVEL_DOCUMENTS_REMINDER");
                    }));

            call(post(reminders()), Caller.CUSTOMER, admin, Map.of("userId", ana))
                    .andExpect(status().isTooManyRequests())
                    .andExpect(jsonPath("$.code").value("REMINDER_TOO_SOON"));
            call(post(reminders()), Caller.CUSTOMER, admin, Map.of("userId", bob)).andExpect(status().isAccepted());
            clock.advance(Duration.ofHours(25));
            call(post(reminders()), Caller.CUSTOMER, admin, Map.of("userId", ana)).andExpect(status().isAccepted());
        }

        @Test
        void only_a_group_admin_reminds_and_only_a_member_who_still_lacks_documents() throws Exception {
            userEvents.onTravelDocumentsUpdated(new UserTravelDocumentsUpdatedEvent(bob, List.of("RO"), List.of(),
                    Instant.now()));

            call(post(reminders()), Caller.CUSTOMER, ana, Map.of("userId", bob)).andExpect(status().isForbidden());
            call(post(reminders()), Caller.CUSTOMER, admin, Map.of("userId", bob))
                    .andExpect(status().isUnprocessableEntity());
            call(post(reminders()), Caller.CUSTOMER, admin, Map.of("userId", outsider))
                    .andExpect(status().isUnprocessableEntity());
            call(post(reminders()), Caller.CUSTOMER, admin, Map.of("userId", admin))
                    .andExpect(status().isUnprocessableEntity());
            UUID ownPlan = plan(outsider, planRequest(2));
            call(post(PLANS + "/" + ownPlan + "/visas/reminders"), Caller.CUSTOMER, outsider,
                    Map.of("userId", ana)).andExpect(status().isForbidden());
        }
    }
}
