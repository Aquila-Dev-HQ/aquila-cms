package dev.aquilacms.cms.items;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.testhost.TestHostApplication;
import com.example.testhost.content.TestPost;
import dev.aquilacms.cms.controller.dto.ItemRequest;
import dev.aquilacms.cms.model.MediaAsset;
import dev.aquilacms.cms.repository.CmsMediaAssetRepository;
import dev.aquilacms.cms.service.CmsValidationException;
import dev.aquilacms.cms.support.AdminSession;
import dev.aquilacms.cms.types.CmsTypeRegistry;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.json.JsonMapper;

/**
 * An image used inside a list of records can't be deleted, whether the item is live or only edited, and also when the
 * record's class has gone. Through the admin API, as the browser does it; the class "goes" by changing the stored
 * {@code _type}. Not {@code @Transactional}, so every request commits.
 */
@SpringBootTest(classes = TestHostApplication.class)
@AutoConfigureMockMvc
class RecordReferencesIT {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String ITEMS = "/cms/api/admin/types/test-post/items/";
    private static final String MEDIA = "/cms/api/admin/media/";
    private static final String LIST_FIELD = "a list field";
    private static final String PENDING = "pending edit";

    @Autowired ItemService items;
    @Autowired RevisionService revisions;
    @Autowired CmsTypeRegistry types;
    @Autowired CmsMediaAssetRepository mediaRepo;
    @Autowired JdbcTemplate jdbc;
    @Autowired MockMvc mvc;

    private RequestPostProcessor session;
    private long image;

    @BeforeEach
    void logInWithAnImage() throws Exception {
        session = AdminSession.login(mvc);
        image = media();
    }

    private long media() {
        MediaAsset a = new MediaAsset();
        a.setFilename("pic.png");
        a.setStoredPath("x/" + System.nanoTime() + ".png");
        a.setMimeType("image/png");
        a.setSizeBytes(1);
        return mediaRepo.save(a).getId();
    }

    // ---- requests -----------------------------------------------------------------------------------------------

    private ResultActions send(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.with(session));
    }

    private void publish(long id) throws Exception {
        send(post(ITEMS + id + "/publish")).andExpect(status().isOk());
    }

    private Map<String, Object> form(long id) throws Exception {
        String body = send(get(ITEMS + id)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain("_refs");
        @SuppressWarnings("unchecked")
        Map<String, Object> data = (Map<String, Object>) asForm(JSON.readValue(body, Map.class).get("data"));
        return data;
    }

    /** As the admin app does it: media and links are read as objects (without a _type) and sent back as their ids. */
    private static Object asForm(Object value) {
        if (value instanceof Map<?, ?> map) {
            if (map.containsKey("id") && !map.containsKey("_type")) {
                return map.get("id");
            }
            Map<Object, Object> out = new LinkedHashMap<>();
            map.forEach((key, v) -> out.put(key, asForm(v)));
            return out;
        }
        return value instanceof List<?> list ? new ArrayList<>(list.stream().map(RecordReferencesIT::asForm).toList())
                : value;
    }

    /** Opens the item, changes one field and saves it. */
    private void change(long id, String field, Object value) throws Exception {
        Map<String, Object> form = form(id);
        form.put(field, value);
        send(put(ITEMS + id).contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(Map.of("data", form)))).andExpect(status().isOk());
    }

    private void assertUsed(long mediaId, String... via) throws Exception {
        send(delete(MEDIA + mediaId)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(containsString("Can't delete pic.png: 1 ")));
        String body = send(get(MEDIA + mediaId + "/usage")).andReturn().getResponse().getContentAsString();
        assertThat(JSON.readValue(body, List.class)).extracting(u -> ((Map<?, ?>) u).get("via"))
                .containsExactlyInAnyOrder((Object[]) via);
    }

    private void assertDeletable(long mediaId) throws Exception {
        send(delete(MEDIA + mediaId)).andExpect(status().isNoContent());
    }

    // ---- fixtures -----------------------------------------------------------------------------------------------

    private long draft(Object... sections) {
        return items.create("test-post", new ItemRequest(null, Map.of("title", "Post", "sections", List.of(sections))))
                .entity().getId();
    }

    private long published(Object... sections) throws Exception {
        long id = draft(sections);
        publish(id);
        return id;
    }

    private static Map<String, Object> gallery(long mediaId) {
        return Map.of("_type", "gallery", "_id", "g1", "images", List.of(mediaId));
    }

    private static Map<String, Object> richText(long mediaId) {
        return Map.of("_type", "text", "_id", "t1", "body", "<p><img data-cms-media=\"" + mediaId + "\"></p>");
    }

    private String stored(long id) {
        return jdbc.queryForObject("select sections from test_post where id = ?", String.class, id);
    }

    private void liveClassGoes(long id, String type) {
        String json = stored(id);
        assertThat(json).contains("\"_type\":\"" + type + "\"");
        jdbc.update("update test_post set sections = ? where id = ?", without(json, type), id);
    }

    private void draftClassGoes(long id, String type) {
        String json = jdbc.queryForObject(
                "select data_json from cms_revision where entity_type = 'test-post' and entity_id = ?", String.class, id);
        assertThat(json).contains("\"_type\":\"" + type + "\"");
        jdbc.update("update cms_revision set data_json = ? where entity_type = 'test-post' and entity_id = ?",
                without(json, type), id);
    }

    private static String without(String json, String type) {
        return json.replace("\"_type\":\"" + type + "\"", "\"_type\":\"gone\"");
    }

    // ---- readable records ---------------------------------------------------------------------------------------

    @Test
    void nestedAndOnlyInADraft() throws Exception {
        long id = published();

        change(id, "sections", List.of(
                Map.of("_type", "notice", "_id", "n1", "text", "Look", "galleries", List.of(gallery(image)))));
        assertUsed(image, PENDING);

        publish(id);
        assertUsed(image, LIST_FIELD);

        change(id, "sections", List.of());
        assertUsed(image, LIST_FIELD); // still in the live item
        publish(id);
        assertDeletable(image);
    }

    @Test
    void unpublishingWithAPendingEditRecordsItsImages() throws Exception {
        long id = published();
        change(id, "sections", List.of(gallery(image)));

        send(post(ITEMS + id + "/unpublish")).andExpect(status().isOk());

        assertUsed(image, LIST_FIELD);
        change(id, "sections", List.of()); // a draft is saved directly
        assertDeletable(image);
    }

    @Test
    void anImageInRichTextIsReportedAsRichTextOnly() throws Exception {
        long id = draft(richText(image));

        assertUsed(image, "rich text");
        assertThat(stored(id)).endsWith(",\"_refs\":{\"media\":[" + image + "]}}]");
    }

    // ---- records whose class has gone ---------------------------------------------------------------------------

    @Test
    void aRecordWithNoClassStillProtectsItsImage() throws Exception {
        long inRichText = media();
        long id = draft(gallery(image), richText(inRichText));
        liveClassGoes(id, "gallery");
        liveClassGoes(id, "text");

        change(id, "summary", "Changed");

        assertUsed(image, LIST_FIELD);
        assertUsed(inRichText, LIST_FIELD);
        change(id, "sections", List.of());
        assertDeletable(image);
        assertDeletable(inRichText);
    }

    @Test
    void soDoesOneInsideARecordThatCanBeRead() throws Exception {
        long id = draft(Map.of("_type", "notice", "_id", "n1", "text", "Look", "galleries", List.of(gallery(image))));
        liveClassGoes(id, "gallery");

        change(id, "summary", "Changed");

        assertUsed(image, LIST_FIELD);
        assertThat(stored(id)).contains("\"_type\":\"notice\"").contains("\"_type\":\"gone\"");
    }

    /** The record was never live, so what it refers to is only known from the edit. */
    @Test
    void aRecordOnlyInAnEditStillProtectsItsImages() throws Exception {
        long inRichText = media();
        long id = published();
        change(id, "sections", List.of(gallery(image), richText(inRichText)));
        draftClassGoes(id, "gallery");
        draftClassGoes(id, "text");

        change(id, "summary", "Changed");
        assertUsed(image, PENDING);
        assertUsed(inRichText, PENDING);
        change(id, "summary", "Changed again"); // now from an edit that was saved with the record already unread
        assertUsed(image, PENDING);

        publish(id);
        assertUsed(image, LIST_FIELD);
        assertUsed(inRichText, LIST_FIELD);
        change(id, "sections", List.of());
        publish(id);
        assertDeletable(image);
        assertDeletable(inRichText);
    }

    /** The live record came from a migration, without _refs; the edit has them, and they must not be lost. */
    @Test
    void theRefsOfTheEditAreUsedWhenTheLiveRecordHasNone() throws Exception {
        long id = published();
        jdbc.update("update test_post set sections = ? where id = ?", "[{\"_type\":\"gallery\",\"_id\":\"g1\","
                + "\"images\":[" + image + "],\"photographer\":null,\"links\":[],\"captions\":[]}]", id);
        change(id, "summary", "Changed");
        liveClassGoes(id, "gallery");
        draftClassGoes(id, "gallery");

        change(id, "summary", "Changed again");
        assertUsed(image, PENDING);
        publish(id);
        assertUsed(image, LIST_FIELD);
    }

    /** The live record's note is older than the edit's, which the CMS wrote: the edit's must win. */
    @Test
    void theRefsOfTheEditWinOverOlderOnesOfTheLiveRecord() throws Exception {
        long older = media();
        long id = published();
        String record = "[{\"_type\":\"gallery\",\"_id\":\"g1\",\"images\":[" + image + "],"
                + "\"photographer\":null,\"links\":[],\"captions\":[]";
        jdbc.update("update test_post set sections = ? where id = ?", record + "}]", id);
        change(id, "summary", "Changed"); // the edit now has the record with the note the CMS made of it
        jdbc.update("update test_post set sections = ? where id = ?",
                record + ",\"_refs\":{\"media\":[" + older + "]}}]", id);
        liveClassGoes(id, "gallery");
        draftClassGoes(id, "gallery");

        change(id, "summary", "Changed again");

        assertUsed(image, PENDING);
        assertDeletable(older);
        publish(id);
        assertUsed(image, LIST_FIELD);
    }

    // ---- what _refs must not disturb ----------------------------------------------------------------------------

    @Test
    void refsAreNoDifferenceBetweenAnEditAndTheLiveItem() throws Exception {
        long id = published(gallery(image));
        TestPost live = (TestPost) items.load(types.get("test-post"), id).entity();
        change(id, "title", "Changed");

        // The edit's sections are equal to the live ones, so there is nothing to change...
        assertThat(revisions.setInPending(types.get("test-post"), "sections", live.getSections(), List.of(id))).isZero();
        assertUsed(image, LIST_FIELD, PENDING);
        // ...and with its title back, nothing is left of it.
        assertThat(revisions.setInPending(types.get("test-post"), "title", "Post", List.of(id))).isEqualTo(1);
        assertUsed(image, LIST_FIELD);
    }

    /** {@code _refs} takes room in the column too, so a list that only fits without it is refused. */
    @Test
    void theLengthCountsTheRefs() {
        Map<String, Object> caption = new LinkedHashMap<>(Map.of("_type", "text", "_id", "c1", "heading", "x"));
        Map<String, Object> form = Map.of("title", "Event", "sections",
                List.of(Map.of("_type", "gallery", "_id", "g1", "images", List.of(image), "captions", List.of(caption))));
        long id = items.create("test-event", new ItemRequest(null, form)).entity().getId();
        int rest = storedEvent(id).length() - 1; // all but the heading
        assertThat(storedEvent(id)).contains("\"_refs\"");

        caption.put("heading", "x".repeat(20000 - rest));
        items.update("test-event", id, new ItemRequest(null, form));
        assertThat(storedEvent(id)).hasSize(20000);

        caption.put("heading", "x".repeat(20001 - rest));
        assertThatThrownBy(() -> items.update("test-event", id, new ItemRequest(null, form)))
                .isInstanceOfSatisfying(CmsValidationException.class, e -> assertThat(e.getErrors())
                        .isEqualTo(Map.of("sections", "is too long: 20001 of at most 20000 characters")));
    }

    private String storedEvent(long id) {
        return jdbc.queryForObject("select sections from test_event where id = ?", String.class, id);
    }
}
