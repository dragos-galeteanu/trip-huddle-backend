package com.triphuddle.api.destination.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.triphuddle.testsupport.security.Caller;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * DST-20: a traveller shares a written itinerary by a public link that anyone opens without signing in, showing the
 * trip as it is now without its people or private notes, until a traveller revokes it.
 */
class ShareIT extends TripApiSupport {

    static final String SHARED = "/api/v1/destinations/shared-itineraries/";

    UUID plan;
    UUID itinerary;

    @BeforeEach
    void aWrittenItinerary() throws Exception {
        plan = plan(traveller, planRequest(2));
        itinerary = idOf(generate(plan, traveller));
        answer(lastRequested(), itineraryAnswer(2));
    }

    String share() throws Exception {
        return body(call(post(ITINERARIES + "/" + itinerary + "/share"), Caller.CUSTOMER, traveller)
                .andExpect(status().isOk())).get("token").asText();
    }

    @Test
    void anyone_with_the_link_reads_the_trip_as_it_is_now_without_its_people_or_notes() throws Exception {
        JsonNode link = body(call(post(ITINERARIES + "/" + itinerary + "/share"), Caller.CUSTOMER, traveller)
                .andExpect(status().isOk()));
        String token = link.get("token").asText();
        assertThat(token).hasSizeGreaterThanOrEqualTo(43);
        assertThat(link.get("url").asText()).isEqualTo("http://localhost:3000/shared/" + token);
        assertThat(link.get("createdBy").asText()).isEqualTo(traveller.toString());
        assertThat(share()).as("the same link again").isEqualTo(token);

        JsonNode shared = body(mvc.perform(get(SHARED + token)).andExpect(status().isOk()));

        assertThat(shared.get("planTitle").asText()).isEqualTo("Lisbon long weekend");
        assertThat(shared.get("destinations").get(0).get("name").asText()).isEqualTo("Lisbon");
        assertThat(shared.get("days")).hasSize(2);
        assertThat(shared.get("days").get(0).get("items").get(0).get("title").asText()).isEqualTo("Tiles");
        assertThat(shared.toString()).as("no people, notes, votes or comments")
                .doesNotContain(traveller.toString()).doesNotContain("Vegetarian")
                .doesNotContain("votes").doesNotContain("commentCount").doesNotContain("requestedBy");

        JsonNode dayOne = itinerary(itinerary, traveller).get("days").get(0).get("items");
        call(delete(ITINERARIES + "/" + itinerary + "/items/" + dayOne.get(0).get("id").asText()), Caller.CUSTOMER,
                traveller).andExpect(status().isOk());
        JsonNode now = body(mvc.perform(get(SHARED + token)));
        assertThat(now.get("version").asInt()).as("live, not a copy").isEqualTo(1);
        assertThat(now.get("days").get(0).get("items").get(0).get("title").asText()).isNotEqualTo("Tiles");
    }

    @Test
    void a_revoked_link_or_a_deleted_plan_opens_nothing() throws Exception {
        String token = share();
        call(get(ITINERARIES + "/" + itinerary + "/share"), Caller.CUSTOMER, traveller)
                .andExpect(jsonPath("$.token").value(token));

        call(delete(ITINERARIES + "/" + itinerary + "/share"), Caller.CUSTOMER, traveller)
                .andExpect(status().isNoContent());
        call(delete(ITINERARIES + "/" + itinerary + "/share"), Caller.CUSTOMER, traveller)
                .andExpect(status().isNoContent());

        mvc.perform(get(SHARED + token)).andExpect(status().isNotFound());
        call(get(ITINERARIES + "/" + itinerary + "/share"), Caller.CUSTOMER, traveller)
                .andExpect(status().isNotFound());
        String again = share();
        assertThat(again).as("a new link").isNotEqualTo(token);

        call(delete(PLANS + "/" + plan), Caller.CUSTOMER, traveller).andExpect(status().isNoContent());
        mvc.perform(get(SHARED + again)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        mvc.perform(get(SHARED + "made-up")).andExpect(status().isNotFound());
    }

    @Test
    void only_its_travellers_share_and_only_a_written_itinerary() throws Exception {
        UUID outsider = planner(Map.of(ACCESS, "true", QUOTA, "2"));
        call(post(ITINERARIES + "/" + itinerary + "/share"), Caller.CUSTOMER, outsider)
                .andExpect(status().isForbidden());
        call(delete(ITINERARIES + "/" + itinerary + "/share"), Caller.CUSTOMER, outsider)
                .andExpect(status().isForbidden());
        call(get(ITINERARIES + "/" + itinerary + "/share"), Caller.SUPPORT, UUID.randomUUID())
                .andExpect(status().isNotFound());

        UUID writing = idOf(generate(plan(traveller, planRequest(2)), traveller));
        call(post(ITINERARIES + "/" + writing + "/share"), Caller.CUSTOMER, traveller)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("ITINERARY_NOT_READY"));
        mvc.perform(put(SHARED + "x")).andExpect(status().isUnauthorized());
    }
}
