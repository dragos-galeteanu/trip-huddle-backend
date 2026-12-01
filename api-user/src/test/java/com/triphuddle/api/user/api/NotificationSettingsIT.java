package com.triphuddle.api.user.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.triphuddle.amqp.user.UserNotificationSettingsUpdatedContract;
import com.triphuddle.amqp.user.UserNotificationSettingsUpdatedEvent;
import com.triphuddle.api.user.entity.UserNotificationSettings;
import com.triphuddle.testsupport.messaging.RecordingMessageProducer;
import com.triphuddle.testsupport.messaging.RecordingMessageProducer.Published;
import com.triphuddle.testsupport.security.Caller;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * USR-13: each user turns kinds of notification off by channel; the emails are checked here, and the pushes they
 * turned off are sent to {@code notification}.
 */
@UserIntegrationTest
class NotificationSettingsIT {

    private static final String SETTINGS = "/api/v1/users/me/notification-settings";

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;
    @Autowired MongoTemplate mongo;
    @Autowired RecordingMessageProducer published;

    @BeforeEach
    void forgetEarlierMessages() {
        published.reset();
    }

    @AfterEach
    void forgetSettings() {
        mongo.remove(new Query(), UserNotificationSettings.class);
    }

    ResultActions change(UUID user, Map<String, Object>... settings) throws Exception {
        return mvc.perform(put(SETTINGS).with(Caller.CUSTOMER.request(user)).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("settings", List.of(settings)))));
    }

    static Map<String, Object> setting(String type, Boolean isPushEnabled, Boolean isEmailEnabled) {
        Map<String, Object> setting = new HashMap<>();
        setting.put("type", type);
        setting.put("isPushEnabled", isPushEnabled);
        setting.put("isEmailEnabled", isEmailEnabled);
        return setting;
    }

    JsonNode of(JsonNode settings, String type) {
        for (JsonNode setting : settings) {
            if (setting.get("type").asText().equals(type)) {
                return setting;
            }
        }
        throw new AssertionError("no " + type);
    }

    @Test
    void everything_is_on_until_turned_off_and_only_what_is_given_changes() throws Exception {
        UUID ana = UUID.randomUUID();
        JsonNode defaults = json.readTree(mvc.perform(get(SETTINGS).with(Caller.CUSTOMER.request(ana)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(defaults).hasSize(7);
        assertThat(defaults.findValuesAsText("isPushEnabled")).containsOnly("true");
        assertThat(of(defaults, "CHAT_MESSAGE").get("isEmailEnabled").isNull()).as("no email").isTrue();
        assertThat(of(defaults, "EXPENSE_REMINDER").get("isEmailEnabled").asBoolean()).isTrue();

        change(ana, setting("CHAT_MESSAGE", false, null), setting("EXPENSE_REMINDER", null, false))
                .andExpect(status().isOk());
        JsonNode changed = json.readTree(change(ana, setting("TRIP_COMMENT", false, null))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());

        assertThat(of(changed, "CHAT_MESSAGE").get("isPushEnabled").asBoolean()).isFalse();
        assertThat(of(changed, "TRIP_COMMENT").get("isPushEnabled").asBoolean()).isFalse();
        assertThat(of(changed, "EXPENSE_REMINDER").get("isPushEnabled").asBoolean()).isTrue();
        assertThat(of(changed, "EXPENSE_REMINDER").get("isEmailEnabled").asBoolean()).isFalse();
        List<UserNotificationSettingsUpdatedEvent> sent = published.published().stream().map(Published::payload)
                .filter(UserNotificationSettingsUpdatedEvent.class::isInstance)
                .map(UserNotificationSettingsUpdatedEvent.class::cast).toList();
        assertThat(sent).hasSize(2);
        assertThat(sent.get(1).disabledPushTypes()).containsExactlyInAnyOrder("CHAT_MESSAGE", "TRIP_COMMENT");
        assertThat(sent.get(1).changedAt()).isAfterOrEqualTo(sent.get(0).changedAt());
        assertThat(published.published()).anySatisfy(p -> assertThat(p.routingKey())
                .isEqualTo(UserNotificationSettingsUpdatedContract.USER_NOTIFICATION_SETTINGS_UPDATED_QUEUE_NAME));

        JsonNode back = json.readTree(change(ana, setting("CHAT_MESSAGE", true, null))
                .andReturn().getResponse().getContentAsString());
        assertThat(of(back, "CHAT_MESSAGE").get("isPushEnabled").asBoolean()).isTrue();
    }

    @Test
    void a_push_only_kind_has_no_email_and_unknown_kinds_are_refused() throws Exception {
        UUID ana = UUID.randomUUID();

        change(ana, setting("CHAT_MESSAGE", null, false)).andExpect(status().isUnprocessableEntity());
        change(ana, setting("NOT_A_KIND", false, null)).andExpect(status().isBadRequest());
        mvc.perform(put(SETTINGS).with(Caller.CUSTOMER.request(ana)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"settings\": []}")).andExpect(status().isBadRequest());
        mvc.perform(get(SETTINGS)).andExpect(status().isUnauthorized());
        assertThat(mongo.count(new Query(), UserNotificationSettings.class)).isZero();
    }

    @Test
    void a_deleted_users_settings_go_here_and_in_notification() throws Exception {
        UUID me = UserTestData.insertUser(jdbc, true);
        change(me, setting("ASSISTANT_REPLY", false, null)).andExpect(status().isOk());
        published.reset();

        mvc.perform(delete("/api/v1/users/" + me).with(Caller.CUSTOMER.request(me))).andExpect(status().isOk());

        assertThat(mongo.count(new Query(), UserNotificationSettings.class)).isZero();
        assertThat(published.published()).extracting(Published::payload)
                .anySatisfy(p -> assertThat(p).isInstanceOfSatisfying(UserNotificationSettingsUpdatedEvent.class,
                        event -> {
                            assertThat(event.userId()).isEqualTo(me);
                            assertThat(event.disabledPushTypes()).isEmpty();
                        }));
    }
}
