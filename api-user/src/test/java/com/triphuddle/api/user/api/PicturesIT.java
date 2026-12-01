package com.triphuddle.api.user.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.cloud.storage.Blob;
import com.google.cloud.storage.BlobId;
import com.google.cloud.storage.BlobInfo;
import com.google.cloud.storage.Storage;
import com.triphuddle.amqp.notification.NotificationEmailType;
import com.triphuddle.amqp.notification.SendEmailRequest;
import com.triphuddle.amqp.user.UserProfilePictureUpdatedEvent;
import com.triphuddle.testsupport.messaging.RecordingMessageProducer;
import com.triphuddle.testsupport.messaging.RecordingMessageProducer.Published;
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
import java.nio.charset.StandardCharsets;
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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * USR-11: with a bucket set up, users upload profile and cover pictures straight to it; what is served is drawn
 * again without the original's EXIF, and only staff remove someone else's. Cloud Storage is a map behind a mock.
 */
@UserIntegrationTest
@TestPropertySource(properties = "app.user.pictures.bucket=pictures-test")
class PicturesIT {

    private static final String USERS = "/api/v1/users";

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

    // The bucket: path to bytes and content type.
    private final Map<String, byte[]> objects = new ConcurrentHashMap<>();
    private final Map<String, String> types = new ConcurrentHashMap<>();

    private UUID me;

    @BeforeEach
    void aUserWithAProfileAndABucket() throws Exception {
        published.reset();
        me = UserTestData.insertUser(jdbc, true);
        jdbc.update("""
                insert into user_profiles (id, user_id, country_code, profile_picture_url, created_at, updated_at)
                values (gen_random_uuid(), ?, 'RO', 'https://linked.example/me.jpg', now(), now())""", me);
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
    }

    @Test
    void aPhoneJpegBecomesTwoSquaresWithoutItsExifAndTheOriginalIsDeleted() throws Exception {
        String original = upload(me, "PROFILE", "image/jpeg", phoneJpeg(900, 600));

        JsonNode profile = body(send(put(USERS + "/me/pictures"), me, Map.of("kind", "PROFILE",
                "objectPath", original)).andExpect(status().isOk()));

        assertThat(objects).doesNotContainKey(original);
        assertThat(objects).hasSize(2);
        objects.forEach((path, bytes) -> {
            assertThat(path).startsWith("users/" + me + "/PROFILE/").endsWith(".jpg");
            assertThat(new String(bytes, StandardCharsets.ISO_8859_1)).doesNotContain("Exif");
            assertThat(types.get(path)).isEqualTo("image/jpeg");
        });
        String large = objects.keySet().stream().filter(path -> path.endsWith("-512.jpg")).findFirst().orElseThrow();
        assertThat(ImageIO.read(new ByteArrayInputStream(objects.get(large))).getWidth()).isEqualTo(512);
        assertThat(profile.get("profilePictureUrl").asText()).isEqualTo("https://storage.example/" + large);
        assertThat(profile.get("profilePictureSizes").get("128").asText()).endsWith("-128.jpg");
        assertThat(published.published()).extracting(Published::payload)
                .anySatisfy(p -> assertThat(p).isInstanceOfSatisfying(UserProfilePictureUpdatedEvent.class,
                        event -> assertThat(event.profilePictureChanged()).isTrue()))
                .anySatisfy(p -> assertThat(p).isInstanceOfSatisfying(SendEmailRequest.class,
                        email -> assertThat(email.type()).isEqualTo(NotificationEmailType.PROFILE_PICTURE_UPDATED)));

        JsonNode summary = body(mvc.perform(get(USERS + "/batch").param("ids", me.toString())
                .with(Caller.CUSTOMER.request(UUID.randomUUID())))).get(0);
        assertThat(summary.get("profilePictureUrl").asText()).as("the small one in lists").endsWith("-128.jpg");
    }

    @Test
    void aNewPictureReplacesTheOldWhoseFilesAreDeletedAndACoverIsFitted() throws Exception {
        set("PROFILE", upload(me, "PROFILE", "image/png", png(300, 300)));
        set("PROFILE", upload(me, "PROFILE", "image/png", png(300, 300)));
        assertThat(objects).hasSize(2);

        JsonNode profile = set("COVER", upload(me, "COVER", "image/png", png(4000, 1000)));

        String cover = objects.keySet().stream().filter(path -> path.contains("/COVER/")).findFirst().orElseThrow();
        BufferedImage fitted = ImageIO.read(new ByteArrayInputStream(objects.get(cover)));
        assertThat(fitted.getWidth()).isEqualTo(1600);
        assertThat(fitted.getHeight()).isEqualTo(400);
        assertThat(profile.get("coverPictureUrl").asText()).isEqualTo("https://storage.example/" + cover);
    }

    @Test
    void uploadsAreLimitedByTypeAndSizeAndNeedAProfile() throws Exception {
        JsonNode url = body(send(post(USERS + "/me/pictures/upload-url"), me, Map.of("kind", "COVER",
                "contentType", "image/webp", "sizeBytes", 8 * 1024 * 1024)).andExpect(status().isOk()));
        assertThat(url.get("objectPath").asText()).startsWith("users/" + me + "/COVER/uploads/");
        assertThat(url.get("requiredHeaders").get("x-goog-content-length-range").asText()).isEqualTo("0,8388608");

        send(post(USERS + "/me/pictures/upload-url"), me, Map.of("kind", "PROFILE", "contentType", "image/webp",
                "sizeBytes", 6 * 1024 * 1024)).andExpect(status().isUnprocessableEntity());
        send(post(USERS + "/me/pictures/upload-url"), me, Map.of("kind", "PROFILE", "contentType", "image/gif",
                "sizeBytes", 10)).andExpect(status().isUnprocessableEntity());
        send(post(USERS + "/me/pictures/upload-url"), me, Map.of("kind", "PROFILE", "contentType", "image/png"))
                .andExpect(status().isBadRequest());
        UUID noProfile = UserTestData.insertUser(jdbc, true);
        send(post(USERS + "/me/pictures/upload-url"), noProfile, Map.of("kind", "PROFILE",
                "contentType", "image/png", "sizeBytes", 10)).andExpect(status().isUnprocessableEntity());
        mvc.perform(post(USERS + "/me/pictures/upload-url")).andExpect(status().isUnauthorized());
    }

    @Test
    void nobodySetsSomeoneElsesUploadAndWhatIsMissingOrNotAPictureIsRefused() throws Exception {
        UUID other = UserTestData.insertUser(jdbc, true);
        String theirs = "users/" + other + "/PROFILE/uploads/" + UUID.randomUUID();
        objects.put(theirs, png(10, 10));
        types.put(theirs, "image/png");

        send(put(USERS + "/me/pictures"), me, Map.of("kind", "PROFILE", "objectPath", theirs))
                .andExpect(status().isUnprocessableEntity());
        send(put(USERS + "/me/pictures"), me, Map.of("kind", "COVER",
                "objectPath", upload(me, "PROFILE", "image/png", png(10, 10))))
                .andExpect(status().isUnprocessableEntity());
        send(put(USERS + "/me/pictures"), me, Map.of("kind", "PROFILE",
                "objectPath", "users/" + me + "/PROFILE/uploads/missing")).andExpect(status().isUnprocessableEntity());
        String fake = upload(me, "PROFILE", "image/png", "not a picture".getBytes(StandardCharsets.UTF_8));
        send(put(USERS + "/me/pictures"), me, Map.of("kind", "PROFILE", "objectPath", fake))
                .andExpect(status().isUnprocessableEntity());

        assertThat(objects).as("the broken upload is deleted too").doesNotContainKey(fake);
        assertThat(jdbc.queryForObject("select profile_picture_url from user_profiles where user_id = ?",
                String.class, me)).isEqualTo("https://linked.example/me.jpg");
    }

    @Test
    void usersRemoveTheirOwnPicturesAndOnlyStaffRemoveSomeoneElses() throws Exception {
        set("PROFILE", upload(me, "PROFILE", "image/png", png(200, 200)));
        set("COVER", upload(me, "COVER", "image/png", png(200, 100)));

        send(delete(USERS + "/me/pictures/PROFILE"), me, null).andExpect(status().isNoContent());
        send(delete(USERS + "/me/pictures/PROFILE"), me, null).andExpect(status().isNoContent());
        assertThat(objects.keySet()).allMatch(path -> path.contains("/COVER/"));

        mvc.perform(delete(USERS + "/" + me + "/pictures/COVER").with(Caller.CUSTOMER.request(UUID.randomUUID())))
                .andExpect(status().isForbidden());
        mvc.perform(delete(USERS + "/" + me + "/pictures/COVER").with(Caller.SUPPORT.request()))
                .andExpect(status().isNoContent());
        assertThat(objects).isEmpty();
        assertThat(jdbc.queryForMap("select profile_picture_url, profile_picture_path, cover_picture_path "
                + "from user_profiles where user_id = ?", me).values()).containsOnlyNulls();
    }

    @Test
    void aDeletedUsersPicturesAreDeleted() throws Exception {
        set("PROFILE", upload(me, "PROFILE", "image/png", png(200, 200)));

        send(delete(USERS + "/" + me), me, null).andExpect(status().isOk());

        assertThat(objects).isEmpty();
    }

    private String upload(UUID userId, String kind, String contentType, byte[] bytes) throws Exception {
        String path = body(send(post(USERS + "/me/pictures/upload-url"), userId, Map.of("kind", kind,
                "contentType", contentType, "sizeBytes", bytes.length)).andExpect(status().isOk())
                .andExpect(jsonPath("$.method").value("PUT"))).get("objectPath").asText();
        objects.put(path, bytes);
        types.put(path, contentType);
        return path;
    }

    private JsonNode set(String kind, String objectPath) throws Exception {
        return body(send(put(USERS + "/me/pictures"), me, Map.of("kind", kind, "objectPath", objectPath))
                .andExpect(status().isOk()));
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
        return encode(width, height, "png");
    }

    private static byte[] encode(int width, int height, String format) throws Exception {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        graphics.setColor(Color.ORANGE);
        graphics.fillRect(0, 0, width, height);
        graphics.dispose();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ImageIO.write(image, format, bytes);
        return bytes.toByteArray();
    }

    // A JPEG with an EXIF block after its start marker, as a phone writes one; its content doesn't matter here.
    private static byte[] phoneJpeg(int width, int height) throws Exception {
        byte[] jpeg = encode(width, height, "jpg");
        byte[] exif = "Exif\0\0MM\0*\0\0\0\b\0\0GPS 44.4N 26.1E".getBytes(StandardCharsets.ISO_8859_1);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE1});
        out.write((exif.length + 2) >> 8);
        out.write((exif.length + 2) & 0xFF);
        out.write(exif);
        out.write(jpeg, 2, jpeg.length - 2);
        return out.toByteArray();
    }
}
