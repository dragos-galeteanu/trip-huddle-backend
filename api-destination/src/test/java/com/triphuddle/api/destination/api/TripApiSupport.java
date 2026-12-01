package com.triphuddle.api.destination.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.triphuddle.amqp.ai.AiJobStatus;
import com.triphuddle.amqp.ai.AiTextCompletedEvent;
import com.triphuddle.amqp.ai.AiTextRequestedEvent;
import com.triphuddle.amqp.license.LicenseTarget;
import com.triphuddle.api.destination.job.ContentJobs;
import com.triphuddle.api.destination.messaging.AiReplyListener;
import com.triphuddle.testsupport.security.Caller;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * What the trip tests share: Lisbon with a museum and a hidden fort, a licensed traveller, and helpers to make
 * plans, have itineraries written and answer the AI worker by hand.
 */
abstract class TripApiSupport extends DestinationApiSupport {

    static final String PLANS = "/api/v1/destinations/trip-plans";
    static final String ITINERARIES = "/api/v1/destinations/itineraries";
    static final String QUOTA = "AI_ITINERARIES_PER_MONTH";

    @Autowired AiReplyListener aiReplies;
    @Autowired ContentJobs contentJobs;

    UUID lisbon;
    UUID museum;
    UUID hidden;
    UUID traveller;

    @BeforeEach
    void lisbon() throws Exception {
        country("PT");
        lisbon = idOf(place("PT", "CITY", "Lisbon", null));
        museum = idOf(place("PT", "POI", "Tile Museum", lisbon));
        hidden = idOf(place("PT", "POI", "Closed Fort", lisbon));
        call(post(PLACES + "/" + hidden + "/hide"), Caller.ADMIN, UUID.randomUUID());
        traveller = planner(Map.of(ACCESS, "true", QUOTA, "2"));
    }

    UUID planner(Map<String, String> entitlements) {
        UUID userId = UUID.randomUUID();
        license(LicenseTarget.USER, userId, entitlements, Instant.now().plus(Duration.ofDays(30)));
        return userId;
    }

    Map<String, Object> planRequest(int days) {
        Map<String, Object> request = new HashMap<>();
        LocalDate start = LocalDate.now().plusDays(10);
        request.put("title", "  Lisbon long weekend  ");
        request.put("startDate", start);
        request.put("endDate", start.plusDays(days - 1L));
        request.put("placeIds", List.of(lisbon));
        request.put("mustSeePlaceIds", List.of(museum));
        request.put("interests", List.of("museums", "food"));
        request.put("notes", " Vegetarian ");
        return request;
    }

    UUID plan(UUID user, Map<String, Object> request) throws Exception {
        return idOf(body(call(post(PLANS), Caller.CUSTOMER, user, request).andExpect(status().isCreated())));
    }

    JsonNode generate(UUID plan, UUID user) throws Exception {
        return body(call(post(PLANS + "/" + plan + "/itineraries"), Caller.CUSTOMER, user)
                .andExpect(status().isAccepted()));
    }

    AiTextRequestedEvent lastRequested() {
        List<AiTextRequestedEvent> all = published.published().stream().map(p -> p.payload())
                .filter(AiTextRequestedEvent.class::isInstance).map(AiTextRequestedEvent.class::cast).toList();
        return all.get(all.size() - 1);
    }

    void answer(AiTextRequestedEvent job, String output) {
        aiReplies.onTextCompleted(new AiTextCompletedEvent(job.jobId(), job.task(), AiJobStatus.COMPLETED, output,
                List.of(), "gpt-test", 1000, 2000, 1, null, Instant.now()));
    }

    String itineraryAnswer(int days) {
        List<String> dayJson = new ArrayList<>();
        for (int day = 1; day <= days; day++) {
            dayJson.add("""
                    {"dayNumber": %d, "title": "Day %d in Lisbon", "summary": "Hills",
                     "items": [
                       {"timeOfDay": "MORNING", "title": "Tiles", "description": "Azulejos", "placeId": "%s",
                        "durationMinutes": 120, "tips": "Go early"},
                       {"timeOfDay": "AFTERNOON", "title": "Fort", "placeId": "%s", "durationMinutes": 0},
                       {"timeOfDay": "night", "title": "Fado", "placeId": "not-a-uuid"},
                       {"timeOfDay": "EVENING", "title": " "}
                     ]}""".formatted(day, day, museum, hidden));
        }
        return "{\"summary\": \"Three easy days\", \"unknown\": true, \"days\": [" + String.join(",", dayJson) + "]}";
    }

    JsonNode itinerary(UUID id, UUID user) throws Exception {
        return body(call(get(ITINERARIES + "/" + id), Caller.CUSTOMER, user).andExpect(status().isOk()));
    }

    int used(UUID ownerId) {
        return jdbc.queryForObject("select coalesce(sum(used), 0) from destination_ai_quota_usage where owner_id = ?",
                Integer.class, ownerId);
    }
}
