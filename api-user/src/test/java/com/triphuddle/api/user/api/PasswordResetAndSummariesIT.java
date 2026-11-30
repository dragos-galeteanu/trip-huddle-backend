package com.triphuddle.api.user.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.triphuddle.amqp.notification.NotificationEmailType;
import com.triphuddle.amqp.notification.SendEmailRequest;
import com.triphuddle.common.service.FirebaseUserService;
import com.triphuddle.testsupport.messaging.RecordingMessageProducer;
import com.triphuddle.testsupport.messaging.RecordingMessageProducer.Published;
import com.triphuddle.testsupport.security.Caller;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * USR-9, the signed-out "forgot password" form, and USR-10, names and pictures for many users in one call.
 */
@UserIntegrationTest
class PasswordResetAndSummariesIT {

    private static final String USERS = "/api/v1/users";

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper json;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    RecordingMessageProducer published;

    @Autowired
    FirebaseUserService firebase;

    @BeforeEach
    void forgetEarlierMessages() throws Exception {
        published.reset();
        given(firebase.generatePasswordResetLink(anyString())).willReturn("https://reset.example/x");
    }

    // --- USR-9 ----------------------------------------------------------------------------------------------------

    @Test
    void theFormNeedsNoTokenAndEmailsTheStoredAddressWhateverItsCase() throws Exception {
        String email = emailOf(UserTestData.insertUser(jdbc, true));

        forgot(email.toUpperCase(), ip()).andExpect(status().isAccepted());

        await().atMost(Duration.ofSeconds(5)).until(() -> resetEmailsTo(email) == 1);
    }

    @Test
    void anUnknownAddressIsAcceptedAlikeButNothingIsSent() throws Exception {
        String nobody = "nobody-" + UUID.randomUUID() + "@example.com";

        forgot(nobody, ip()).andExpect(status().isAccepted());

        await().during(Duration.ofMillis(300)).atMost(Duration.ofSeconds(2)).until(() -> resetEmailsTo(nobody) == 0);
    }

    @Test
    void aMalformedAddressIsABadRequest() throws Exception {
        forgot("not-an-address", ip()).andExpect(status().isBadRequest());
    }

    @Test
    void anAddressGetsAtMostThreeEmailsAnHourButIsStillAnswered202() throws Exception {
        String email = emailOf(UserTestData.insertUser(jdbc, true));

        for (int i = 0; i < 4; i++) {
            // A new IP each time, so only the address's limit applies.
            forgot(email, ip()).andExpect(status().isAccepted());
        }

        await().atMost(Duration.ofSeconds(5)).until(() -> resetEmailsTo(email) == 3);
        await().during(Duration.ofMillis(300)).atMost(Duration.ofSeconds(2)).until(() -> resetEmailsTo(email) == 3);
    }

    @Test
    void anIpAddressAsksForAtMostTwentyAnHour() throws Exception {
        String ip = ip();
        for (int i = 0; i < 20; i++) {
            forgot("nobody-" + UUID.randomUUID() + "@example.com", ip).andExpect(status().isAccepted());
        }
        String email = emailOf(UserTestData.insertUser(jdbc, true));

        forgot(email, ip).andExpect(status().isAccepted());
        forgot(email, "unrelated-proxy, " + ip()).andExpect(status().isAccepted());

        // Only the second, from another address than the gateway saw for the first twenty.
        await().atMost(Duration.ofSeconds(5)).until(() -> resetEmailsTo(email) == 1);
        await().during(Duration.ofMillis(300)).atMost(Duration.ofSeconds(2)).until(() -> resetEmailsTo(email) == 1);
    }

    @Test
    void theTableKeepsHashesNotAddresses() throws Exception {
        String email = emailOf(UserTestData.insertUser(jdbc, true));
        String ip = ip();

        forgot(email, ip).andExpect(status().isAccepted());

        List<Map<String, Object>> rows = jdbc.queryForList(
                "select email_hash, ip_hash from user_password_reset_requests where email_hash = encode(sha256(?::bytea), 'hex')",
                email.toLowerCase());
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).values()).noneMatch(v -> v.equals(email) || v.equals(ip));
    }

    // --- USR-10 ---------------------------------------------------------------------------------------------------

    @Test
    void summariesComeInTheOrderAskedWithPicturesAndWithoutDisabledDeletedOrUnknownUsers() throws Exception {
        UUID withPicture = UserTestData.insertUser(jdbc, true);
        UUID withoutProfile = UserTestData.insertUser(jdbc, true);
        UUID disabled = UserTestData.insertUser(jdbc, true);
        UUID deleted = UserTestData.insertUser(jdbc, true);
        jdbc.update("""
                insert into user_profiles (id, user_id, country_code, profile_picture_url, created_at, updated_at)
                values (gen_random_uuid(), ?, 'RO', 'https://pic.example/ana', now(), now())""", withPicture);
        jdbc.update("update users set disabled_at = now() where id = ?", disabled);
        jdbc.update("update users set deleted_at = now() where id = ?", deleted);

        mvc.perform(get(USERS + "/batch").param("ids", ids(withoutProfile, disabled, UUID.randomUUID(), deleted,
                        withPicture, withoutProfile)).with(Caller.CUSTOMER.request()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].id").value(withoutProfile.toString()))
                .andExpect(jsonPath("$[0].profilePictureUrl").value(nullValue()))
                .andExpect(jsonPath("$[1].id").value(withPicture.toString()))
                .andExpect(jsonPath("$[1].firstName").value("Ana"))
                .andExpect(jsonPath("$[1].profilePictureUrl").value("https://pic.example/ana"));
    }

    @Test
    void summariesNeedATokenAndAtMostAHundredIds() throws Exception {
        String tooMany = ids(Stream.generate(UUID::randomUUID).limit(101).toArray(UUID[]::new));

        mvc.perform(get(USERS + "/batch").param("ids", ids(UUID.randomUUID()))).andExpect(status().isUnauthorized());
        mvc.perform(get(USERS + "/batch").param("ids", tooMany).with(Caller.CUSTOMER.request()))
                .andExpect(status().isUnprocessableEntity());
    }

    private ResultActions forgot(String email, String forwardedFor) throws Exception {
        return mvc.perform(post(USERS + "/forgot-password").header("X-Forwarded-For", forwardedFor)
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of("email", email))));
    }

    private long resetEmailsTo(String email) {
        return published.published().stream().map(Published::payload)
                .filter(p -> p instanceof SendEmailRequest sent && sent.type() == NotificationEmailType.PASSWORD_RESET
                        && sent.recipientEmail().equals(email))
                .count();
    }

    private String emailOf(UUID userId) {
        return jdbc.queryForObject("select email from users where id = ?", String.class, userId);
    }

    private static String ip() {
        return "ip-" + UUID.randomUUID();
    }

    private static String ids(UUID... ids) {
        return Stream.of(ids).map(UUID::toString).collect(Collectors.joining(","));
    }
}
