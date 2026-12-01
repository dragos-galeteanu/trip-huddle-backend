package com.triphuddle.api.destination.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.triphuddle.amqp.ai.AiJobStatus;
import com.triphuddle.amqp.ai.AiTextCompletedEvent;
import com.triphuddle.amqp.ai.AiTextRequestedEvent;
import com.triphuddle.amqp.chat.AssistantRequestedEvent;
import com.triphuddle.amqp.destination.AssistantRepliedEvent;
import com.triphuddle.amqp.destination.TripActivityEvent;
import com.triphuddle.amqp.destination.TripActivityType;
import com.triphuddle.amqp.license.LicenseTarget;
import com.triphuddle.api.destination.messaging.AssistantEventListener;
import com.triphuddle.api.destination.repository.AiUsageRepository;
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
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * DST-16: Huddle AI's answers to group chats: who may ask, what it is shown, the proposals it may make and how
 * travellers apply, reject, or find them stale or expired. The worker is answered by hand.
 */
@DisplayNameGeneration(DisplayNameGenerator.ReplaceUnderscores.class)
class AssistantIT extends TripApiSupport {

    static final String PROPOSALS = "/api/v1/destinations/assistant-proposals";

    @Autowired AssistantEventListener assistantEvents;
    @Autowired AiUsageRepository usage;

    UUID groupId;
    UUID admin;
    UUID ana;
    UUID plan;
    UUID itinerary;
    List<String> dayOne;

    @BeforeEach
    void aGroupTripWithAnItinerary() throws Exception {
        groupId = UUID.randomUUID();
        license(LicenseTarget.GROUP, groupId, Map.of(ACCESS, "true", QUOTA, "2"),
                Instant.now().plus(Duration.ofDays(30)));
        admin = UUID.randomUUID();
        ana = UUID.randomUUID();
        member(groupId, admin, "ADMIN");
        member(groupId, ana, "MEMBER");
        Map<String, Object> request = planRequest(2);
        request.put("groupId", groupId);
        plan = plan(admin, request);
        itinerary = idOf(generate(plan, admin));
        answer(lastRequested(), itineraryAnswer(2));
        dayOne = new ArrayList<>();
        itinerary(itinerary, ana).get("days").get(0).get("items").forEach(item -> dayOne.add(item.get("id").asText()));
        published.reset();
    }

    UUID ask(UUID requester, UUID planId, String prompt) {
        UUID requestId = UUID.randomUUID();
        assistantEvents.onRequested(new AssistantRequestedEvent(requestId, UUID.randomUUID(), groupId, requester,
                planId, prompt, List.of(new AssistantRequestedEvent.ContextMessage(admin, "Saturday is too much",
                Instant.now())), "pt"));
        return requestId;
    }

    AssistantRepliedEvent replied(UUID requestId) {
        List<AssistantRepliedEvent> replies = published.published().stream().map(p -> p.payload())
                .filter(AssistantRepliedEvent.class::isInstance).map(AssistantRepliedEvent.class::cast)
                .filter(reply -> reply.requestId().equals(requestId)).toList();
        assertThat(replies).hasSize(1);
        return replies.get(0);
    }

    String proposal(String type, Object itineraryId, int dayNumber, String items, String removeIds, String placeIds) {
        return """
                {"reply": "Here is a calmer Saturday", "proposal": {"type": "%s", "itineraryId": "%s",
                 "dayNumber": %d, "summary": "Calmer day", "items": [%s], "removeItemIds": [%s],
                 "placeIds": [%s]}}""".formatted(type, itineraryId, dayNumber, items, removeIds, placeIds);
    }

    String item(String title, Object placeId) {
        return """
                {"timeOfDay": "AFTERNOON", "title": "%s", "description": "", "placeId": "%s",
                 "durationMinutes": 90, "tips": ""}""".formatted(title, placeId);
    }

    UUID proposed(String answer) {
        UUID requestId = ask(ana, plan, "Make Saturday calmer");
        answer(lastRequested(), answer);
        AssistantRepliedEvent reply = replied(requestId);
        assertThat(reply.status()).isEqualTo("READY");
        return reply.proposalId();
    }

    ResultActions decide(UUID proposalId, String decision, UUID user) throws Exception {
        return call(post(PROPOSALS + "/" + proposalId + "/" + decision), Caller.CUSTOMER, user);
    }

    // The IDs of a page's proposals, not of the places inside them.
    List<String> idsOf(JsonNode page) {
        List<String> ids = new ArrayList<>();
        page.get("data").forEach(proposal -> ids.add(proposal.get("id").asText()));
        return ids;
    }

        List<TripActivityEvent> activities(TripActivityType type) {
        return published.published().stream().map(p -> p.payload()).filter(TripActivityEvent.class::isInstance)
                .map(TripActivityEvent.class::cast).filter(event -> event.type() == type).toList();
    }

    @Nested
    class Asking {

        @Test
        void a_member_with_the_groups_license_is_answered_from_the_trip_as_it_stands() {
            ask(ana, null, "Make Saturday more food, less walking");

            AiTextRequestedEvent job = lastRequested();
            assertThat(job.task()).isEqualTo("group-assistant");
            assertThat(job.systemPrompt()).contains("Portuguese");
            assertThat(job.userPrompt()).contains(itinerary.toString()).contains(dayOne.get(0))
                    .contains(museum.toString()).contains("Saturday is too much")
                    .contains("Make Saturday more food, less walking");
            assertThat(job.jsonSchema()).contains("REPLACE_DAY");
            assertThat(used(groupId)).as("no itinerary quota").isOne();
        }

        @Test
        void outsiders_groups_without_a_license_and_a_spent_budget_are_refused_and_a_request_is_taken_once() {
            UUID outsider = UUID.randomUUID();
            assertThat(replied(ask(outsider, null, "Hi")).reason()).isEqualTo("NOT_A_MEMBER");

            UUID unlicensed = UUID.randomUUID();
            UUID member = UUID.randomUUID();
            member(unlicensed, member, "MEMBER");
            UUID requestId = UUID.randomUUID();
            assistantEvents.onRequested(new AssistantRequestedEvent(requestId, UUID.randomUUID(), unlicensed, member,
                    null, "Hi", List.of(), null));
            assertThat(replied(requestId).reason()).isEqualTo("NO_LICENSE");
            assertThat(replied(requestId).status()).isEqualTo("UNAVAILABLE");

            usage.addTokens(LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC), 1_000_000_000L, 0);
            assertThat(replied(ask(ana, null, "Hi")).reason()).isEqualTo("BUDGET");

            published.reset();
            UUID again = UUID.randomUUID();
            AssistantRequestedEvent twice = new AssistantRequestedEvent(again, UUID.randomUUID(), groupId, admin,
                    null, "Hi", List.of(), "en");
            assistantEvents.onRequested(twice);
            assistantEvents.onRequested(twice);
            assertThat(published.published()).as("the budget refusal, once").hasSize(1);
        }

        @Test
        void without_a_trip_it_only_talks_and_a_plan_of_another_group_is_not_used() {
            UUID otherGroup = UUID.randomUUID();
            license(LicenseTarget.GROUP, otherGroup, Map.of(ACCESS, "true"), Instant.now().plus(Duration.ofDays(30)));
            UUID loner = UUID.randomUUID();
            member(otherGroup, loner, "ADMIN");
            UUID requestId = UUID.randomUUID();

            assistantEvents.onRequested(new AssistantRequestedEvent(requestId, UUID.randomUUID(), otherGroup, loner,
                    plan, "Where should we go?", List.of(), "en"));

            assertThat(lastRequested().userPrompt()).contains("no upcoming trip plan").doesNotContain(plan.toString());
            answer(lastRequested(), proposal("REPLACE_DAY", itinerary, 1, item("Tiles", museum), "", ""));
            AssistantRepliedEvent reply = replied(requestId);
            assertThat(reply.status()).isEqualTo("READY");
            assertThat(reply.reply()).isEqualTo("Here is a calmer Saturday");
            assertThat(reply.proposalId()).isNull();
        }

        @Test
        void a_failed_unreadable_or_empty_answer_fails_and_a_late_one_is_ignored() {
            UUID failed = ask(ana, plan, "Hi");
            AiTextRequestedEvent job = lastRequested();
            aiReplies.onTextCompleted(new AiTextCompletedEvent(job.jobId(), job.task(),
                    AiJobStatus.FAILED, null, List.of(), "gpt-test", 0, 0, 1, "down",
                    Instant.now()));
            assertThat(replied(failed).status()).isEqualTo("FAILED");

            UUID garbled = ask(ana, plan, "Hi");
            answer(lastRequested(), "not json");
            assertThat(replied(garbled).status()).isEqualTo("FAILED");

            UUID empty = ask(ana, plan, "Hi");
            job = lastRequested();
            answer(job, "{\"reply\": \" \", \"proposal\": null}");
            assertThat(replied(empty).status()).isEqualTo("FAILED");
            answer(job, "{\"reply\": \"Late\", \"proposal\": null}");
            assertThat(replied(empty).status()).as("still only the first").isEqualTo("FAILED");
        }

        @Test
        void a_proposal_holds_only_what_the_trip_has_and_otherwise_is_dropped_keeping_the_reply() {
            UUID wrongItinerary = ask(ana, plan, "Hi");
            answer(lastRequested(), proposal("REPLACE_DAY", UUID.randomUUID(), 1, item("Tiles", museum), "", ""));
            assertThat(replied(wrongItinerary).proposalId()).isNull();

            UUID wrongDay = ask(ana, plan, "Hi");
            answer(lastRequested(), proposal("REPLACE_DAY", itinerary, 9, item("Tiles", museum), "", ""));
            assertThat(replied(wrongDay).proposalId()).isNull();

            UUID unknownItems = ask(ana, plan, "Hi");
            answer(lastRequested(), proposal("REMOVE_ITEMS", itinerary, 1, "", "\"" + UUID.randomUUID() + "\"", ""));
            assertThat(replied(unknownItems).proposalId()).isNull();

            UUID hiddenPlaces = ask(ana, plan, "Hi");
            answer(lastRequested(), proposal("SUGGEST_PLACES", "", 0, "", "", "\"" + hidden + "\", \"x\""));
            assertThat(replied(hiddenPlaces).proposalId()).isNull();

            UUID unknownType = ask(ana, plan, "Hi");
            answer(lastRequested(), proposal("TELEPORT", itinerary, 1, "", "", ""));
            assertThat(replied(unknownType).reply()).isEqualTo("Here is a calmer Saturday");
        }
    }

    @Nested
    class Proposals {

        @Test
        void a_new_day_is_previewed_voted_on_and_applied_for_everyone() throws Exception {
            UUID proposalId = proposed(proposal("REPLACE_DAY", itinerary, 1,
                    item("Tiles, slowly", museum) + "," + item("Lunch", hidden) + "," + item(" ", ""), "", ""));
            assertThat(activities(TripActivityType.PROPOSAL_CREATED)).singleElement()
                    .satisfies(event -> assertThat(event.targetId()).isEqualTo(proposalId));

            JsonNode preview = body(call(get(PROPOSALS + "/" + proposalId), Caller.CUSTOMER, admin)
                    .andExpect(status().isOk()));
            assertThat(preview.get("type").asText()).isEqualTo("REPLACE_DAY");
            assertThat(preview.get("status").asText()).isEqualTo("PROPOSED");
            assertThat(preview.get("items")).hasSize(2);
            assertThat(preview.get("items").get(0).get("place").get("id").asText()).isEqualTo(museum.toString());
            assertThat(preview.get("items").get(1).get("place").isNull()).as("a hidden place is not linked").isTrue();
            assertThat(preview.get("summary").asText()).isEqualTo("Calmer day");

            call(put(PLANS + "/" + plan + "/votes"), Caller.CUSTOMER, ana,
                    Map.of("targetType", "PROPOSAL", "targetId", proposalId, "value", 1)).andExpect(status().isOk());
            assertThat(body(call(get(PROPOSALS + "/" + proposalId), Caller.CUSTOMER, admin)).get("votes").get("up")
                    .asInt()).isOne();

            decide(proposalId, "apply", admin).andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("APPLIED"))
                    .andExpect(jsonPath("$.decidedByUserId").value(admin.toString()));
            JsonNode applied = itinerary(itinerary, ana);
            assertThat(applied.get("version").asInt()).isOne();
            assertThat(applied.get("days").get(0).get("items")).hasSize(2);
            assertThat(applied.get("days").get(0).get("items").get(0).get("title").asText()).isEqualTo("Tiles, slowly");
            TripActivityEvent event = activities(TripActivityType.PROPOSAL_APPLIED).get(0);
            assertThat(event.actorUserId()).isEqualTo(admin);
            assertThat(event.params()).containsEntry("version", "1").containsEntry("proposalType", "REPLACE_DAY");
            decide(proposalId, "apply", ana).andExpect(status().isUnprocessableEntity());
            decide(proposalId, "reject", ana).andExpect(status().isUnprocessableEntity());
            call(put(PLANS + "/" + plan + "/votes"), Caller.CUSTOMER, ana,
                    Map.of("targetType", "PROPOSAL", "targetId", proposalId, "value", -1))
                    .andExpect(status().isUnprocessableEntity());
        }

        @Test
        void items_are_added_or_removed_and_suggested_places_have_nothing_to_apply() throws Exception {
            UUID add = proposed(proposal("ADD_ITEMS", itinerary, 2, item("Fado night", ""), "", ""));
            decide(add, "apply", ana).andExpect(status().isOk());
            JsonNode added = itinerary(itinerary, ana).get("days").get(1).get("items");
            assertThat(added.get(added.size() - 1).get("title").asText()).isEqualTo("Fado night");

            UUID remove = proposed(proposal("REMOVE_ITEMS", itinerary, 1, "",
                    "\"" + dayOne.get(1) + "\", \"" + dayOne.get(2) + "\"", ""));
            decide(remove, "apply", ana).andExpect(status().isOk());
            assertThat(itinerary(itinerary, ana).get("days").get(0).get("items")).hasSize(dayOne.size() - 2);

            UUID suggest = proposed(proposal("SUGGEST_PLACES", "", 0, "", "", "\"" + museum + "\""));
            JsonNode preview = body(call(get(PROPOSALS + "/" + suggest), Caller.CUSTOMER, ana));
            assertThat(preview.get("places").get(0).get("id").asText()).isEqualTo(museum.toString());
            decide(suggest, "apply", ana).andExpect(status().isUnprocessableEntity());
            decide(suggest, "reject", ana).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REJECTED"));
            assertThat(activities(TripActivityType.PROPOSAL_REJECTED)).hasSize(1);
        }

        @Test
        void a_day_changed_since_makes_the_proposal_stale() throws Exception {
            UUID proposalId = proposed(proposal("REPLACE_DAY", itinerary, 1, item("Tiles", museum), "", ""));
            List<String> reversed = new ArrayList<>(dayOne);
            Collections.reverse(reversed);
            call(put(ITINERARIES + "/" + itinerary + "/days/1/order"), Caller.CUSTOMER, admin, reversed);

            decide(proposalId, "apply", ana).andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("PROPOSAL_STALE"))
                    .andExpect(jsonPath("$.message").value(containsString("day changed")));
            assertThat(body(call(get(PROPOSALS + "/" + proposalId), Caller.CUSTOMER, ana)).get("status").asText())
                    .isEqualTo("STALE");
            assertThat(activities(TripActivityType.PROPOSAL_STALE)).as("for the chat to show it")
                    .singleElement().satisfies(stale -> {
                        assertThat(stale.targetId()).isEqualTo(proposalId);
                        assertThat(stale.actorUserId()).isEqualTo(ana);
                        assertThat(stale.travellerUserIds()).containsExactlyInAnyOrder(admin, ana);
                        assertThat(stale.params()).containsEntry("proposalType", "REPLACE_DAY");
                    });
        }

        @Test
        void a_proposal_expires_after_48_hours_whether_the_job_or_a_traveller_finds_it_first() throws Exception {
            UUID byJob = proposed(proposal("REPLACE_DAY", itinerary, 1, item("Tiles", museum), "", ""));
            UUID byTraveller = proposed(proposal("ADD_ITEMS", itinerary, 2, item("Fado", ""), "", ""));
            clock.advance(Duration.ofHours(49));

            decide(byTraveller, "apply", ana).andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("PROPOSAL_EXPIRED"));
            contentJobs.run();

            assertThat(body(call(get(PROPOSALS + "/" + byJob), Caller.CUSTOMER, ana)).get("status").asText())
                    .isEqualTo("EXPIRED");
            assertThat(body(call(get(PROPOSALS + "/" + byTraveller), Caller.CUSTOMER, ana)).get("status").asText())
                    .isEqualTo("EXPIRED");
            assertThat(activities(TripActivityType.PROPOSAL_EXPIRED)).as("once each, by nobody")
                    .extracting(TripActivityEvent::targetId).containsExactlyInAnyOrder(byJob, byTraveller);
            assertThat(activities(TripActivityType.PROPOSAL_EXPIRED)).allSatisfy(expired ->
                    assertThat(expired.actorUserId()).isNull());
        }

        @Test
        void a_plans_proposals_are_listed_newest_first_by_status_a_page_at_a_time() throws Exception {
            UUID rejected = proposed(proposal("REPLACE_DAY", itinerary, 1, item("Tiles", museum), "", ""));
            decide(rejected, "reject", ana).andExpect(status().isOk());
            UUID added = proposed(proposal("ADD_ITEMS", itinerary, 2, item("Fado", ""), "", ""));
            UUID suggested = proposed(proposal("SUGGEST_PLACES", "", 0, "", "", "\"" + museum + "\""));
            call(put(PLANS + "/" + plan + "/votes"), Caller.CUSTOMER, admin,
                    Map.of("targetType", "PROPOSAL", "targetId", added, "value", 1)).andExpect(status().isOk());
            String list = PLANS + "/" + plan + "/assistant-proposals";

            JsonNode open = body(call(get(list + "?status=PROPOSED"), Caller.CUSTOMER, ana)
                    .andExpect(status().isOk()));
            assertThat(idsOf(open))
                    .containsExactlyInAnyOrder(added.toString(), suggested.toString());
            JsonNode votedOn = open.get("data").get(0).get("id").asText().equals(added.toString())
                    ? open.get("data").get(0) : open.get("data").get(1);
            assertThat(votedOn.get("votes").get("up").asInt()).isEqualTo(1);
            assertThat(votedOn.get("summary").asText()).isEqualTo("Calmer day");
            JsonNode closed = body(call(get(list + "?status=REJECTED&status=APPLIED"), Caller.CUSTOMER, ana));
            assertThat(idsOf(closed)).containsExactly(rejected.toString());

            JsonNode first = body(call(get(list + "?limit=2"), Caller.CUSTOMER, ana));
            assertThat(first.get("data")).hasSize(2);
            JsonNode second = body(call(get(list + "?limit=2&cursor=" + first.get("nextCursor").asText()),
                    Caller.CUSTOMER, ana));
            List<String> all = new ArrayList<>(idsOf(first));
            all.addAll(idsOf(second));
            assertThat(all).containsExactlyInAnyOrder(rejected.toString(), added.toString(), suggested.toString());
            List<Instant> created = all.stream().map(id -> {
                try {
                    return Instant.parse(body(call(get(PROPOSALS + "/" + id), Caller.CUSTOMER, ana))
                            .get("createdAt").asText());
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            }).toList();
            assertThat(created).as("newest first").isSortedAccordingTo(Comparator.reverseOrder());

            UUID outsider = planner(Map.of(ACCESS, "true"));
            call(get(list), Caller.CUSTOMER, outsider).andExpect(status().isForbidden());
            call(get(list), Caller.INSPECTOR, UUID.randomUUID()).andExpect(status().isOk());
            call(get(list + "?status=NOPE"), Caller.CUSTOMER, ana).andExpect(status().isBadRequest());
        }

        @Test
        void only_travellers_decide_and_staff_may_look() throws Exception {
            UUID proposalId = proposed(proposal("REPLACE_DAY", itinerary, 1, item("Tiles", museum), "", ""));
            UUID outsider = planner(Map.of(ACCESS, "true"));

            call(get(PROPOSALS + "/" + proposalId), Caller.CUSTOMER, outsider).andExpect(status().isForbidden());
            decide(proposalId, "apply", outsider).andExpect(status().isForbidden());
            call(get(PROPOSALS + "/" + proposalId), Caller.SUPPORT, UUID.randomUUID()).andExpect(status().isOk());
            call(post(PROPOSALS + "/" + proposalId + "/apply"), Caller.SUPPORT, UUID.randomUUID())
                    .andExpect(status().isForbidden());
            call(get(PROPOSALS + "/" + UUID.randomUUID()), Caller.SUPPORT, UUID.randomUUID())
                    .andExpect(status().isNotFound());
        }
    }
}
