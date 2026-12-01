package com.triphuddle.api.destination.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.triphuddle.amqp.license.LicenseTarget;
import com.triphuddle.api.destination.repository.QuotaRepository;
import com.triphuddle.api.destination.service.QuotaPeriod;
import com.triphuddle.testsupport.security.Caller;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * DST-17: a user sees their own and their groups' access and AI itinerary quota, and nothing about other groups.
 */
class AccessIT extends TripApiSupport {

    static final String MY_ACCESS = "/api/v1/destinations/me/access";

    @Autowired QuotaRepository quotaRepository;

    JsonNode accessOf(UUID user) throws Exception {
        return body(call(get(MY_ACCESS), Caller.CUSTOMER, user).andExpect(status().isOk()));
    }

    JsonNode groupIn(JsonNode access, UUID groupId) {
        for (JsonNode group : access.get("groups")) {
            if (group.get("groupId").asText().equals(groupId.toString())) {
                return group;
            }
        }
        throw new AssertionError("no group " + groupId);
    }

    @Test
    void a_traveller_sees_their_access_and_this_months_itineraries_used_and_when_they_reset() throws Exception {
        generate(plan(traveller, planRequest(2)), traveller);
        answer(lastRequested(), itineraryAnswer(2));

        JsonNode self = accessOf(traveller).get("self");

        assertThat(self.has("groupId")).isFalse();
        assertThat(self.get("hasAccess").asBoolean()).isTrue();
        assertThat(self.get("graceUntil").isNull()).isTrue();
        assertThat(self.get("itineraryQuota").get("limit").asInt()).isEqualTo(2);
        assertThat(self.get("itineraryQuota").get("used").asInt()).isEqualTo(1);
        assertThat(Instant.parse(self.get("itineraryQuota").get("resetsAt").asText()))
                .isEqualTo(QuotaPeriod.nextStart(clock.instant()));
        assertThat(accessOf(traveller).get("groups")).isEmpty();
    }

    @Test
    void each_of_my_groups_shows_its_own_license_and_quota_and_other_groups_never_appear() throws Exception {
        UUID ana = UUID.randomUUID();
        UUID licensed = UUID.randomUUID();
        UUID unlicensed = UUID.randomUUID();
        UUID someoneElses = UUID.randomUUID();
        member(licensed, ana, "MEMBER");
        member(unlicensed, ana, "ADMIN");
        member(someoneElses, UUID.randomUUID(), "ADMIN");
        license(LicenseTarget.GROUP, licensed, Map.of(ACCESS, "true", QUOTA, "unlimited"),
                Instant.now().plus(Duration.ofDays(30)));
        license(LicenseTarget.GROUP, someoneElses, Map.of(ACCESS, "true", QUOTA, "10"),
                Instant.now().plus(Duration.ofDays(30)));
        quotaRepository.tryTake(LicenseTarget.GROUP, licensed, QUOTA, QuotaPeriod.of(clock.instant()), 100);

        JsonNode access = accessOf(ana);

        assertThat(access.get("self").get("hasAccess").asBoolean()).as("no license of her own").isFalse();
        assertThat(access.get("self").get("itineraryQuota").get("limit").asInt()).isZero();
        assertThat(access.get("groups")).hasSize(2);
        JsonNode group = groupIn(access, licensed);
        assertThat(group.get("hasAccess").asBoolean()).isTrue();
        assertThat(group.get("itineraryQuota").get("limit").isNull()).as("unlimited").isTrue();
        assertThat(group.get("itineraryQuota").get("used").asInt()).isEqualTo(1);
        JsonNode without = groupIn(access, unlicensed);
        assertThat(without.get("hasAccess").asBoolean()).isFalse();
        assertThat(without.get("itineraryQuota").get("limit").asInt()).isZero();
        assertThat(access.toString()).doesNotContain(someoneElses.toString());
    }

    @Test
    void access_past_the_period_end_shows_until_when_the_grace_lasts_and_then_ends() throws Exception {
        UUID renewing = UUID.randomUUID();
        Instant ended = clock.instant().minus(Duration.ofHours(1)).truncatedTo(ChronoUnit.SECONDS);
        license(LicenseTarget.USER, renewing, Map.of(ACCESS, "true"), ended);

        JsonNode inGrace = accessOf(renewing).get("self");
        assertThat(inGrace.get("hasAccess").asBoolean()).isTrue();
        assertThat(Instant.parse(inGrace.get("graceUntil").asText())).isEqualTo(ended.plus(Duration.ofHours(48)));

        clock.advance(Duration.ofHours(48));
        JsonNode lapsed = accessOf(renewing).get("self");
        assertThat(lapsed.get("hasAccess").asBoolean()).isFalse();
        assertThat(lapsed.get("graceUntil").isNull()).isTrue();
    }

    @Test
    void anyone_signed_in_may_ask_and_nobody_else() throws Exception {
        JsonNode newcomer = accessOf(UUID.randomUUID()).get("self");
        assertThat(newcomer.get("hasAccess").asBoolean()).isFalse();
        assertThat(newcomer.get("itineraryQuota").get("used").asInt()).isZero();

        mvc.perform(get(MY_ACCESS)).andExpect(status().isUnauthorized());
    }
}
