package com.triphuddle.api.group.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.cloud.storage.Blob;
import com.google.cloud.storage.BlobId;
import com.google.cloud.storage.BlobInfo;
import com.google.cloud.storage.Storage;
import com.triphuddle.amqp.group.GroupUpdatedContract;
import com.triphuddle.amqp.group.GroupUpdatedEvent;
import com.triphuddle.testsupport.IntegrationTest;
import com.triphuddle.testsupport.messaging.RecordingMessageProducer;
import com.triphuddle.testsupport.security.Caller;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.net.URL;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * GRP-6: a group's Admins upload its picture straight to the bucket; it is drawn again as two squares, the group's
 * chat hears of the change, and staff may remove it. Cloud Storage is a map behind a mock.
 */
@IntegrationTest
@TestPropertySource(properties = "app.group.pictures.bucket=groups-test")
class GroupPicturesIT {

    private static final String GROUPS = "/api/v1/groups";

    @MockBean
    Storage storage;

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper json;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    RecordingMessageProducer published;

    private final Map<String, byte[]> objects = new ConcurrentHashMap<>();
    private final Map<String, String> types = new ConcurrentHashMap<>();

    private UUID admin;
    private UUID member;
    private UUID group;

    @BeforeEach
    void aGroupWithAnAdminAMemberAndABucket() throws Exception {
        given(storage.signUrl(any(BlobInfo.class), anyLong(), any(), any(Storage.SignUrlOption[].class)))
                .willAnswer(invocation -> new URL("https://storage.example/" + ((BlobInfo) invocation.getArgument(0))
                        .getName()));
        given(storage.get(any(BlobId.class))).willAnswer(invocation -> {
            String path = ((BlobId) invocation.getArgument(0)).getName();
            if (!objects.containsKey(path)) {
                return null;
            }
            Blob blob = mock(Blob.class);
            given(blob.getSize()).willReturn((long) objects.get(path).length);
            given(blob.getContentType()).willReturn(types.get(path));
            given(blob.getContent()).willReturn(objects.get(path));
            return blob;
        });
        given(storage.create(any(BlobInfo.class), any(byte[].class))).willAnswer(invocation -> {
            BlobInfo info = invocation.getArgument(0);
            objects.put(info.getName(), invocation.getArgument(1));
            types.put(info.getName(), info.getContentType());
            return null;
        });
        given(storage.delete(any(BlobId.class))).willAnswer(invocation ->
                objects.remove(((BlobId) invocation.getArgument(0)).getName()) != null);

        admin = UUID.randomUUID();
        member = UUID.randomUUID();
        group = UUID.fromString(body(send(post(GROUPS), admin, Map.of("name", "Lisbon trip"))
                .andExpect(status().isCreated())).get("id").asText());
        jdbc.update("""
                insert into group_memberships (id, group_id, user_id, role, created_at, updated_at)
                values (gen_random_uuid(), ?, ?, 'MEMBER', now(), now())""", group, member);
        published.reset();
    }

    @Test
    void anAdminSetsThePictureAsTwoSquaresAndTheChatHearsOfIt() throws Exception {
        String original = upload(admin, png(800, 400));

        JsonNode response = body(send(put(GROUPS + "/" + group + "/picture"), admin, Map.of("objectPath", original))
                .andExpect(status().isOk()));

        assertThat(objects).doesNotContainKey(original).hasSize(2);
        String large = objects.keySet().stream().filter(path -> path.endsWith("-512.jpg")).findFirst().orElseThrow();
        assertThat(large).startsWith("groups/" + group + "/");
        assertThat(ImageIO.read(new ByteArrayInputStream(objects.get(large))).getWidth()).isEqualTo(400);
        assertThat(response.get("pictureUrl").asText()).isEqualTo("https://storage.example/" + large);
        assertThat(response.get("pictureSizes").get("128").asText()).endsWith("-128.jpg");
        published.assertPublished(new GroupUpdatedEvent(group, "Lisbon trip"),
                GroupUpdatedContract.GROUP_UPDATED_QUEUE_NAME);
        assertThat(body(send(get(GROUPS + "/" + group), member, null)).get("pictureUrl").asText()).endsWith("-512.jpg");

        send(put(GROUPS + "/" + group + "/picture"), admin, Map.of("objectPath", upload(admin, png(300, 300))))
                .andExpect(status().isOk());
        assertThat(objects).as("the old squares are deleted").hasSize(2).doesNotContainKey(large);
    }

    @Test
    void onlyAdminsUploadAndSetAndOnlyTheirOwnGroupsUploads() throws Exception {
        send(post(GROUPS + "/" + group + "/picture/upload-url"), member,
                Map.of("contentType", "image/png", "sizeBytes", 10)).andExpect(status().isForbidden());
        send(put(GROUPS + "/" + group + "/picture"), member, Map.of("objectPath", "x"))
                .andExpect(status().isForbidden());
        send(post(GROUPS + "/" + group + "/picture/upload-url"), admin,
                Map.of("contentType", "image/png", "sizeBytes", 6 * 1024 * 1024))
                .andExpect(status().isUnprocessableEntity());

        UUID otherGroup = UUID.fromString(body(send(post(GROUPS), admin, Map.of("name", "Other")))
                .get("id").asText());
        String forOther = body(send(post(GROUPS + "/" + otherGroup + "/picture/upload-url"), admin,
                Map.of("contentType", "image/png", "sizeBytes", 10))).get("objectPath").asText();
        send(put(GROUPS + "/" + group + "/picture"), admin, Map.of("objectPath", forOther))
                .andExpect(status().isUnprocessableEntity());
        String broken = upload(admin, "not a picture".getBytes());
        send(put(GROUPS + "/" + group + "/picture"), admin, Map.of("objectPath", broken))
                .andExpect(status().isUnprocessableEntity());
        assertThat(objects).doesNotContainKey(broken);
    }

    @Test
    void adminsAndStaffRemoveThePictureAndADeletedGroupLosesIt() throws Exception {
        send(put(GROUPS + "/" + group + "/picture"), admin, Map.of("objectPath", upload(admin, png(200, 200))));

        send(delete(GROUPS + "/" + group + "/picture"), member, null).andExpect(status().isForbidden());
        mvc.perform(delete(GROUPS + "/" + group + "/picture").with(Caller.SUPPORT.request()))
                .andExpect(status().isNoContent());
        send(delete(GROUPS + "/" + group + "/picture"), admin, null).andExpect(status().isNoContent());
        assertThat(objects).isEmpty();
        assertThat(body(send(get(GROUPS + "/" + group), admin, null)).get("pictureUrl").isNull()).isTrue();

        send(put(GROUPS + "/" + group + "/picture"), admin, Map.of("objectPath", upload(admin, png(200, 200))));
        send(delete(GROUPS + "/" + group), admin, null).andExpect(status().isOk());
        assertThat(objects).isEmpty();
    }

    private String upload(UUID userId, byte[] bytes) throws Exception {
        String path = body(send(post(GROUPS + "/" + group + "/picture/upload-url"), userId,
                Map.of("contentType", "image/png", "sizeBytes", bytes.length)).andExpect(status().isOk()))
                .get("objectPath").asText();
        objects.put(path, bytes);
        types.put(path, "image/png");
        return path;
    }

    private ResultActions send(MockHttpServletRequestBuilder request, UUID userId, Object body) throws Exception {
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        }
        return mvc.perform(request.with(Caller.CUSTOMER.request(userId)));
    }

    private JsonNode body(ResultActions actions) throws Exception {
        return json.readTree(actions.andReturn().getResponse().getContentAsString());
    }

    private static byte[] png(int width, int height) throws Exception {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        graphics.setColor(Color.GREEN);
        graphics.fillRect(0, 0, width, height);
        graphics.dispose();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ImageIO.write(image, "png", bytes);
        return bytes.toByteArray();
    }
}
