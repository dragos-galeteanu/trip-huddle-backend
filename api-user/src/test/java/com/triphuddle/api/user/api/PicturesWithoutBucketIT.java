package com.triphuddle.api.user.api;

import com.triphuddle.testsupport.security.Caller;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * USR-11: without a bucket, uploads are refused, so clients hide the control; linked pictures can still be removed.
 */
@UserIntegrationTest
class PicturesWithoutBucketIT {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void uploadsAreRefusedAndALinkedPictureIsStillRemoved() throws Exception {
        UUID me = UserTestData.insertUser(jdbc, true);
        jdbc.update("""
                insert into user_profiles (id, user_id, country_code, cover_picture_url, created_at, updated_at)
                values (gen_random_uuid(), ?, 'RO', 'https://linked.example/cover.jpg', now(), now())""", me);

        mvc.perform(post("/api/v1/users/me/pictures/upload-url").with(Caller.CUSTOMER.request(me))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"kind\": \"PROFILE\", \"contentType\": \"image/png\", \"sizeBytes\": 10}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.message").value("Picture uploads are not enabled on this server"));
        mvc.perform(delete("/api/v1/users/me/pictures/COVER").with(Caller.CUSTOMER.request(me)))
                .andExpect(status().isNoContent());

        assertThat(jdbc.queryForObject(
                "select cover_picture_url from user_profiles where user_id = ?", String.class, me)).isNull();
    }
}
