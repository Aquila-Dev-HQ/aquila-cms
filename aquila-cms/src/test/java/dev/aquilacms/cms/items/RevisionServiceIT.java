package dev.aquilacms.cms.items;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.testhost.TestHostApplication;
import com.example.testhost.content.TestPriorities;
import dev.aquilacms.cms.controller.dto.ItemRequest;
import dev.aquilacms.cms.items.values.ReadMode;
import dev.aquilacms.cms.model.MediaAsset;
import dev.aquilacms.cms.repository.CmsMediaAssetRepository;
import dev.aquilacms.cms.service.CmsConflictException;
import dev.aquilacms.cms.service.CmsValidationException;
import dev.aquilacms.cms.support.AdminSession;
import dev.aquilacms.cms.types.CmsTypeDescriptor;
import dev.aquilacms.cms.types.CmsTypeRegistry;
import jakarta.persistence.EntityManager;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.assertj.core.api.InstanceOfAssertFactories;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.UnexpectedRollbackException;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * Not {@code @Transactional}: every service call commits on its own, as behind an HTTP request, and the assertions
 * read committed rows with plain SQL. Tables are shared with other ITs, so each test uses its own unique token.
 */
@SpringBootTest(classes = TestHostApplication.class)
@AutoConfigureMockMvc
class RevisionServiceIT {

    @Autowired ItemService items;
    @Autowired RevisionService revisions;
    @Autowired ItemBinder binder;
    @Autowired CmsTypeRegistry types;
    @Autowired JdbcTemplate jdbc;
    @Autowired CmsMediaAssetRepository mediaRepo;
    @Autowired EntityManager em;
    @Autowired PlatformTransactionManager txManager;
    @Autowired MockMvc mvc;
    @Autowired TestPriorities priorities;

    @AfterEach
    void restoreOptions() {
        priorities.reset();
    }

    private CmsTypeDescriptor post() {
        return types.get("test-post");
    }

    private static String token() {
        // Letters only, and still unique: each hex digit becomes its own letter (0-9 -> g-p). Turning every digit into
        // the same "x" made two tokens equal now and then, and these ITs share one database.
        return UUID.randomUUID().toString().replace("-", "").substring(0, 12).chars()
                .map(c -> Character.isDigit(c) ? 'g' + (c - '0') : c)
                .collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append).toString();
    }

    private static ItemRequest form(String title, String summary, String meta) {
        Map<String, Object> data = new HashMap<>();
        data.put("title", title);
        data.put("summary", summary);
        data.put("metaDescription", meta);
        return new ItemRequest(null, data);
    }

    private long draft(String title) {
        return items.create("test-post", form(title, "live summary", "live meta")).entity().getId();
    }

    private long published(String title) {
        long id = draft(title);
        revisions.publish("test-post", id);
        return id;
    }

    private String liveTitle(long id) {
        return jdbc.queryForObject("select title from test_post where id = ?", String.class, id);
    }

    private int revisionRows(long id) {
        return jdbc.queryForObject("select count(*) from cms_revision where entity_type = 'test-post' and entity_id = ?",
                Integer.class, id);
    }

    private String title(ItemRequest r) {
        return (String) r.data().get("title");
    }

    @Test
    void editOfPublishedGoesToRevision() {
        String t = token();
        long id = published("Live " + t);

        items.update("test-post", id, form("Edited " + t, "live summary", "live meta"));

        assertThat(liveTitle(id)).isEqualTo("Live " + t);
        assertThat(revisions.pending(post(), id)).get().satisfies(r -> assertThat(title(r)).isEqualTo("Edited " + t));
        assertThat(revisionRows(id)).isEqualTo(1);
    }

    @Test
    void editEqualToLiveDeletesRevision() {
        String t = token();
        long media = newMedia();
        long id = draft("Live " + t);
        ItemRequest live = form("Live " + t, "live summary", "live meta");
        live.data().put("cover", media);
        items.update("test-post", id, live);
        revisions.publish("test-post", id);
        ItemRequest edited = form("Edited " + t, "live summary", "live meta");
        edited.data().put("cover", media);
        items.update("test-post", id, edited);
        assertThat(revisions.pending(post(), id)).isPresent();
        assertThat(referenceRows(id)).hasSize(1);

        items.update("test-post", id, live);

        assertThat(revisions.pending(post(), id)).isEmpty();
        assertThat(revisionRows(id)).isZero();
        // The live cover is not a "pending edit" use any more.
        assertThat(referenceRows(id)).isEmpty();
    }

    @Test
    void invalidEditOfPublishedLeavesLiveAndRevision() throws InterruptedException {
        String t = token();
        long id = published("Live " + t);
        items.update("test-post", id, form("A " + t, "live summary", "live meta"));
        Object updatedAt = jdbc.queryForObject("select updated_at from test_post where id = ?", Object.class, id);
        Thread.sleep(5);

        // One transaction, so we can flush and read back what that flush wrote (JdbcTemplate shares the transaction's
        // connection). A later rollback would hide a bad write, so the checks must happen before it. Catching the
        // exception inside the transaction is only for this test: it is exactly what the binder's contract forbids in
        // real code, which is why the copy must be impossible to flush. The edit is invalid (blank title) but also
        // changes valid fields, which would be written if the half-applied copy were ever flushed.
        // The service's own transaction joined ours and marked it rollback-only when the exception left it, so the
        // outer commit reports UnexpectedRollbackException: the rollback is what we want.
        assertThatThrownBy(() -> new TransactionTemplate(txManager).executeWithoutResult(s -> {
            assertThatThrownBy(() -> items.update("test-post", id, form("", "changed summary", "changed meta")))
                    .isInstanceOfSatisfying(CmsValidationException.class,
                            e -> assertThat(e.getErrors()).containsKey("title"));
            em.flush();
            assertLiveUnchanged(id, t, updatedAt);
        })).isInstanceOf(UnexpectedRollbackException.class);

        assertLiveUnchanged(id, t, updatedAt);
        assertThat(revisions.pending(post(), id)).get().satisfies(r -> {
            assertThat(title(r)).isEqualTo("A " + t);
            assertThat(r.data()).containsEntry("summary", "live summary");
        });
    }

    private void assertLiveUnchanged(long id, String t, Object updatedAt) {
        assertThat(jdbc.queryForObject("select updated_at from test_post where id = ?", Object.class, id))
                .isEqualTo(updatedAt);
        assertThat(liveTitle(id)).isEqualTo("Live " + t);
        assertThat(jdbc.queryForObject("select summary from test_post where id = ?", String.class, id))
                .isEqualTo("live summary");
        assertThat(jdbc.queryForObject("select meta_description from test_post_seo where id = ?", String.class, id))
                .isEqualTo("live meta");
    }

    @Test
    void publishAppliesRevision() {
        String t = token();
        long id = published("Live " + t);
        Object publishedAt = jdbc.queryForObject("select published_at from test_post where id = ?", Object.class, id);
        items.update("test-post", id, form("Edited " + t, "new summary", "new meta"));

        revisions.publish("test-post", id);

        assertThat(liveTitle(id)).isEqualTo("Edited " + t);
        assertThat(jdbc.queryForObject("select meta_description from test_post_seo where id = ?", String.class, id))
                .isEqualTo("new meta");
        assertThat(revisions.pending(post(), id)).isEmpty();
        assertThat(jdbc.queryForObject("select published_at from test_post where id = ?", Object.class, id))
                .isEqualTo(publishedAt);

        // Re-publishing with nothing pending is a no-op.
        revisions.publish("test-post", id);
        assertThat(jdbc.queryForObject("select published_at from test_post where id = ?", Object.class, id))
                .isEqualTo(publishedAt);
    }

    @Test
    void firstPublishSetsPublishedAt() {
        long id = draft("First " + token());
        assertThat(jdbc.queryForObject("select published_at from test_post where id = ?", Object.class, id)).isNull();

        revisions.publish("test-post", id);

        assertThat(jdbc.queryForObject("select published_at from test_post where id = ?", Object.class, id)).isNotNull();
        assertThat(jdbc.queryForObject("select status from test_post where id = ?", String.class, id))
                .isEqualTo("PUBLISHED");
    }

    @Test
    void unpublishAppliesRevisionThenDrafts() {
        String t = token();
        long id = published("Live " + t);
        items.update("test-post", id, form("Edited " + t, "live summary", "live meta"));

        revisions.unpublish("test-post", id);

        assertThat(liveTitle(id)).isEqualTo("Edited " + t);
        assertThat(jdbc.queryForObject("select status from test_post where id = ?", String.class, id))
                .isEqualTo("DRAFT");
        assertThat(revisions.pending(post(), id)).isEmpty();
    }

    @Test
    void discardDropsRevision() {
        String t = token();
        long id = published("Live " + t);
        items.update("test-post", id, form("Edited " + t, "live summary", "live meta"));

        revisions.discard("test-post", id);

        assertThat(revisions.pending(post(), id)).isEmpty();
        assertThat(liveTitle(id)).isEqualTo("Live " + t);
    }

    @Test
    void discardWithoutRevisionIs409() {
        long id = published("Live " + token());

        assertThatThrownBy(() -> revisions.discard("test-post", id))
                .isInstanceOf(CmsConflictException.class).hasMessage("no unpublished changes");
    }

    private long newMedia() {
        MediaAsset asset = new MediaAsset();
        asset.setFilename("m.png");
        asset.setStoredPath("x/" + token() + ".png");
        asset.setMimeType("image/png");
        asset.setSizeBytes(1);
        return mediaRepo.save(asset).getId();
    }

    private List<Map<String, Object>> referenceRows(long id) {
        return jdbc.queryForList("""
                select target_type, target_id, kind from cms_reference
                where source_type = 'test-post' and source_id = ? and kind = 'REVISION'""", id);
    }

    @Test
    void revisionMediaRecorded() {
        long media = newMedia();
        long inText = newMedia();
        long id = published("Live " + token());
        ItemRequest withCover = form("Live cover", "live summary", "live meta");
        withCover.data().put("cover", media);
        withCover.data().put("body", "<p><img data-cms-media=\"" + inText + "\"></p>");

        items.update("test-post", id, withCover);

        List<Map<String, Object>> rows = referenceRows(id);
        assertThat(rows).hasSize(2).allSatisfy(r -> assertThat(r).containsEntry("TARGET_TYPE", "cms-media")
                .containsEntry("KIND", "REVISION"));
        assertThat(rows).extracting(r -> r.get("TARGET_ID")).containsExactlyInAnyOrder(media, inText);

        revisions.discard("test-post", id);
        assertThat(referenceRows(id)).isEmpty();
    }

    @Test
    void staleRevisionDropsUnknownAndRejectsBadValue() {
        String t = token();
        long id = published("Live " + t);

        writeRevision(id, "{\"slug\":\"stale-" + t + "\",\"data\":{\"title\":\"T " + t + "\",\"gone\":1}}");
        revisions.publish("test-post", id);
        assertThat(liveTitle(id)).isEqualTo("T " + t);
        assertThat(jdbc.queryForObject("select slug from test_post where id = ?", String.class, id))
                .isEqualTo("stale-" + t);
        // The revision has no key for summary or the extension's metaDescription (as if saved before those fields
        // existed): they keep their live values rather than being cleared.
        assertThat(jdbc.queryForObject("select summary from test_post where id = ?", String.class, id))
                .isEqualTo("live summary");
        assertThat(jdbc.queryForObject("select meta_description from test_post_seo where id = ?", String.class, id))
                .isEqualTo("live meta");
        assertThat(revisions.pending(post(), id)).isEmpty();

        writeRevision(id, "{\"data\":{\"title\":\"T2 " + t + "\",\"views\":\"abc\"}}");
        assertThatThrownBy(() -> revisions.publish("test-post", id))
                .isInstanceOfSatisfying(CmsValidationException.class,
                        e -> assertThat(e.getErrors()).containsKey("views"));
        // The failed publish rolled back: the revision survives for the editor to fix, the live row is unchanged.
        assertThat(liveTitle(id)).isEqualTo("T " + t);
        assertThat(revisions.pending(post(), id)).isPresent();
    }

    @Test
    void workingCopyShowsRevision() {
        String t = token();
        long id = published("Live " + t);
        items.update("test-post", id, form("Edited " + t, "live summary", "live meta"));

        Map<String, Object> read = new TransactionTemplate(txManager)
                .execute(s -> binder.read(revisions.workingCopy(post(), id), ReadMode.ADMIN));

        assertThat(read).containsEntry("title", "Edited " + t);
        assertThat(liveTitle(id)).isEqualTo("Live " + t);
    }

    @Test
    void workingCopyKeepsLiveValuesForKeysTheRevisionLacks() {
        String t = token();
        long id = published("Live " + t);
        writeRevision(id, "{\"data\":{\"title\":\"Old " + t + "\"}}");

        Map<String, Object> read = new TransactionTemplate(txManager)
                .execute(s -> binder.read(revisions.workingCopy(post(), id), ReadMode.ADMIN));

        assertThat(read).containsEntry("title", "Old " + t)
                .containsEntry("summary", "live summary")
                .containsEntry("metaDescription", "live meta");
    }

    @Test
    void publishSlugTakenMeanwhileIs400() {
        String t = token();
        long id = published("Live " + t);
        ItemRequest withSlug = new ItemRequest("later-" + t, form("Edited " + t, "live summary", "live meta").data());
        items.update("test-post", id, withSlug);
        items.create("test-post", new ItemRequest("later-" + t, form("Other " + t, null, null).data()));

        assertThatThrownBy(() -> revisions.publish("test-post", id))
                .isInstanceOfSatisfying(CmsValidationException.class,
                        e -> assertThat(e.getErrors()).containsEntry("slug", "already in use"));
        assertThat(revisions.pending(post(), id)).isPresent();
    }

    @Test
    void nonPublishableIs409() {
        long id = items.create("test-author", new ItemRequest(null, Map.of("name", "Ann " + token()))).entity().getId();

        assertThatThrownBy(() -> revisions.publish("test-author", id)).isInstanceOf(CmsConflictException.class)
                .hasMessage("test-author can't be published");
        assertThatThrownBy(() -> revisions.unpublish("test-author", id)).isInstanceOf(CmsConflictException.class);
        assertThatThrownBy(() -> revisions.discard("test-author", id)).isInstanceOf(CmsConflictException.class);
    }

    private void writeRevision(long id, String json) {
        jdbc.update("delete from cms_revision where entity_type = 'test-post' and entity_id = ?", id);
        jdbc.update("""
                insert into cms_revision (entity_type, entity_id, state, data_json, created_at, updated_at)
                values ('test-post', ?, 'PENDING', ?, current_timestamp, current_timestamp)""", id, json);
    }

    /** Its class went while the edit was waiting, so only the pending edit holds this record, not the live item. */
    @Test
    void aRecordOnlyInThePendingEditIsKeptWhenItsClassGoes() {
        long id = published("Live " + token());
        ItemRequest edit = form("Edited", "live summary", "live meta");
        edit.data().put("sections", List.of(Map.of("_type", "text", "_id", "t1", "heading", "Hello")));
        items.update("test-post", id, edit);
        String json = jdbc.queryForObject("select data_json from cms_revision where entity_type = 'test-post'"
                + " and entity_id = ?", String.class, id);
        assertThat(json).contains("\"_type\":\"text\"");
        jdbc.update("update cms_revision set data_json = ? where entity_type = 'test-post' and entity_id = ?",
                json.replace("\"_type\":\"text\"", "\"_type\":\"gone\""), id);

        Map<String, Object> shown = new TransactionTemplate(txManager).execute(
                s -> binder.read(revisions.workingCopy(post(), id), ReadMode.ADMIN));
        assertThat(shown.get("sections")).asInstanceOf(InstanceOfAssertFactories.list(Map.class)).singleElement()
                .satisfies(r -> assertThat(r.get("_unknown")).isEqualTo(true));

        edit.data().put("title", "Edited again");
        edit.data().put("sections", shown.get("sections"));
        items.update("test-post", id, edit);
        revisions.publish("test-post", id);

        assertThat(liveTitle(id)).isEqualTo("Edited again");
        assertThat(jdbc.queryForObject("select sections from test_post where id = ?", String.class, id))
                .contains("\"_type\":\"gone\"").contains("\"heading\":\"Hello\"").doesNotContain("_unknown");
    }

    // ---- lists of records ---------------------------------------------------------------------------------------

    private static final JsonMapper JSON = JsonMapper.builder().build();

    /** Keys and values in turn; unlike Map.of it takes null values, keeps the order and can be changed. */
    private static Map<String, Object> record(Object... keysAndValues) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (int i = 0; i < keysAndValues.length; i += 2) {
            out.put((String) keysAndValues[i], keysAndValues[i + 1]);
        }
        return out;
    }

    private static Map<String, Object> text(String id, String heading) {
        return record("_type", "text", "_id", id, "heading", heading);
    }

    private static ItemRequest withSections(Object... sections) {
        ItemRequest form = form("Live", "live summary", "live meta");
        form.data().put("sections", List.of(sections));
        return form;
    }

    private long publishedWith(Object... sections) {
        long id = items.create("test-post", withSections(sections)).entity().getId();
        revisions.publish("test-post", id);
        return id;
    }

    private String storedSections(long id) {
        return jdbc.queryForObject("select sections from test_post where id = ?", String.class, id);
    }

    private void storeSections(long id, String json) {
        jdbc.update("update test_post set sections = ? where id = ?", json, id);
    }

    private static List<Object> headings(List<?> sections) {
        return sections.stream().<Object>map(r -> ((Map<?, ?>) r).get("heading")).toList();
    }

    /** The headings in the stored list, in order. */
    private List<Object> liveHeadings(long id) {
        return headings(JSON.readValue(storedSections(id), List.class));
    }

    private String liveStatus(long id) {
        return jdbc.queryForObject("select status from test_post where id = ?", String.class, id);
    }

    /** One request to the admin API, answered with the item. */
    private Map<?, ?> admin(MockHttpServletRequestBuilder request) throws Exception {
        String body = mvc.perform(request.with(AdminSession.login(mvc))).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JSON.readValue(body, Map.class);
    }

    private Map<?, ?> readForm(long id) throws Exception {
        return (Map<?, ?>) admin(get("/cms/api/admin/types/test-post/items/" + id)).get("data");
    }

    /** Saves the form and tells whether the item then has a pending edit. */
    private boolean pendingAfterSaving(long id, Map<?, ?> data) throws Exception {
        Map<?, ?> saved = admin(put("/cms/api/admin/types/test-post/items/" + id)
                .contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(Map.of("data", asForm(data)))));
        return (Boolean) saved.get("hasPendingRevision");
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
        return value instanceof List<?> list ? list.stream().map(RevisionServiceIT::asForm).toList() : value;
    }

    /** A record of every kind of field, a nested one, and none with an _id or with all its keys. */
    private Object[] sectionsWithoutIds() {
        long photographer = items.create("test-author", new ItemRequest(null, Map.of("name", "Ann " + token())))
                .entity().getId();
        return new Object[] {
                record("_type", "text", "heading", "Hello", "body", "<p>Hi &amp; <strong>bye</strong></p>", "tone", "CALM"),
                record("_type", "gallery", "images", List.of(newMedia(), newMedia()), "photographer", photographer,
                        "links", List.of(record("label", "Site", "url", "https://e.org"))),
                record("_type", "notice", "text", "Look")};
    }

    @Test
    void sameFormTwiceLeavesNoPendingEdit() throws Exception {
        long id = publishedWith(sectionsWithoutIds());

        assertThat(pendingAfterSaving(id, readForm(id))).isFalse();
        assertThat(pendingAfterSaving(id, readForm(id))).isFalse();
        assertThat(revisionRows(id)).isZero();
    }

    /** Here the records get their _id while they are only an edit; it has to be the one that goes live. */
    @Test
    void sameFormTwiceLeavesNoPendingEditWhenTheRecordsCameWithoutIdsInAnEdit() throws Exception {
        long id = published("Live");
        assertThat(pendingAfterSaving(id, withSections(sectionsWithoutIds()).data())).isTrue();
        Map<?, ?> shown = readForm(id);
        assertThat(pendingAfterSaving(id, shown)).isTrue();
        assertThat(readForm(id)).isEqualTo(shown);

        revisions.publish("test-post", id);

        assertThat(readForm(id)).isEqualTo(shown);
        assertThat(pendingAfterSaving(id, shown)).isFalse();
    }

    @Test
    void changeInsideARecordIsPending() {
        long id = publishedWith(text("t1", "Before"), record("_type", "gallery", "_id", "g1", "links",
                List.of(record("_id", "l1", "label", "Before", "url", "https://e.org"))));
        String live = storedSections(id);

        items.update("test-post", id, withSections(text("t1", "Before"), record("_type", "gallery", "_id", "g1", "links",
                List.of(record("_id", "l1", "label", "After", "url", "https://e.org")))));

        assertThat(revisions.pending(post(), id).orElseThrow().data().get("sections").toString()).contains("label=After");
        assertThat(storedSections(id)).isEqualTo(live);
    }

    @Test
    void publishAppliesAChangeInsideARecord() {
        long id = publishedWith(text("t1", "Before"));
        items.update("test-post", id, withSections(text("t1", "After"), text("t2", "New")));

        revisions.publish("test-post", id);

        assertThat(liveHeadings(id)).containsExactly("After", "New");
        assertThat(storedSections(id)).contains("\"_id\":\"t1\"").contains("\"_id\":\"t2\"");
        assertThat(revisionRows(id)).isZero();
    }

    @Test
    void discardDropsAChangeInsideARecord() {
        long id = publishedWith(text("t1", "Before"));
        String live = storedSections(id);
        items.update("test-post", id, withSections(text("t1", "After")));

        revisions.discard("test-post", id);

        assertThat(revisionRows(id)).isZero();
        assertThat(storedSections(id)).isEqualTo(live);
        assertThat(shownHeadings(id)).containsExactly("Before");
    }

    /** What the admin shows for the item. */
    private List<Object> shownHeadings(long id) {
        Map<String, Object> read = new TransactionTemplate(txManager)
                .execute(s -> binder.read(revisions.workingCopy(post(), id), ReadMode.ADMIN));
        return headings((List<?>) read.get("sections"));
    }

    @Test
    void workingCopyShowsThePendingRecords() {
        long id = publishedWith(text("t1", "Before"));
        items.update("test-post", id, withSections(text("t2", "New"), text("t1", "After")));

        assertThat(shownHeadings(id)).containsExactly("New", "After");
        assertThat(liveHeadings(id)).containsExactly("Before");
    }

    @Test
    void reorderingIsAChange() {
        long id = publishedWith(text("t1", "One"), text("t2", "Two"));

        items.update("test-post", id, withSections(text("t2", "Two"), text("t1", "One")));

        assertThat(revisions.pending(post(), id)).isPresent();
        revisions.publish("test-post", id);
        assertThat(liveHeadings(id)).containsExactly("Two", "One");
    }

    @Test
    void unpublishWithAStaleSelectInsideARecord() {
        Map<String, Object> notice = record("_type", "notice", "_id", "n1", "text", "Look", "priority", "high");
        long live = publishedWith(notice);
        long withEdit = publishedWith(text("t1", "Before"));
        items.update("test-post", withEdit, withSections(notice));
        priorities.onlyLow();

        // Publishing is still refused, as for a select of the item itself (CmsOptionsIT).
        assertThatThrownBy(() -> revisions.publish("test-post", withEdit)).isInstanceOfSatisfying(
                CmsValidationException.class, e -> assertThat(e.getErrors())
                        .isEqualTo(Map.of("sections[0].priority", "must be one of: low")));
        for (long id : List.of(live, withEdit)) {
            revisions.unpublish("test-post", id);

            assertThat(liveStatus(id)).isEqualTo("DRAFT");
            assertThat(storedSections(id)).contains("\"priority\":\"high\"");
        }
        // Now a draft without a pending edit, so nothing but the check of the item as it stands can refuse it.
        assertThatThrownBy(() -> revisions.publish("test-post", live)).isInstanceOfSatisfying(
                CmsValidationException.class, e -> assertThat(e.getErrors())
                        .isEqualTo(Map.of("sections[0].priority", "must be one of: low")));
        assertThat(liveStatus(live)).isEqualTo("DRAFT");
    }

    @Test
    void aFieldRemovedFromARecordClassIsDroppedOnPublish() {
        long id = publishedWith(text("t1", "Before"));
        writeRevision(id, """
                {"data":{"sections":[{"_type":"text","_id":"t1","heading":"After","gone":{"x":1}}]}}""");
        assertThat(shownHeadings(id)).containsExactly("After");

        revisions.publish("test-post", id);

        assertThat(liveHeadings(id)).containsExactly("After");
        assertThat(storedSections(id)).doesNotContain("gone");
        assertThat(revisionRows(id)).isZero();
    }

    /** The draft is as a migration or an older version of the record class left it; the CMS never checked it. */
    @Test
    void publishingADraftChecksTheRulesInsideItsRecords() {
        long id = draft("Live");
        storeSections(id, """
                [{"_type":"gone","_id":"x1"},
                 {"_type":"notice","_id":"n1","text":" ","priority":"urgent"},
                 {"_type":"gallery","_id":"g1","links":[{"_type":"test-author-link","_id":"l1","url":"https://e.org"}]}]""");

        assertThatThrownBy(() -> revisions.publish("test-post", id)).isInstanceOfSatisfying(
                CmsValidationException.class, e -> assertThat(e.getErrors())
                        .containsOnlyKeys("sections[1].text", "sections[1].priority", "sections[2].links[0].label")
                        .containsEntry("sections[1].priority", "must be one of: low, high"));
        assertThat(liveStatus(id)).isEqualTo("DRAFT");

        // A record the CMS can't read is not checked, and doesn't stop the item.
        storeSections(id, "[{\"_type\":\"gone\",\"_id\":\"x1\"}]");
        revisions.publish("test-post", id);
        assertThat(liveStatus(id)).isEqualTo("PUBLISHED");
    }

    /** Only options are let through; a broken constraint is refused, as for a field of the item itself. */
    @Test
    void unpublishChecksTheConstraintsInsideRecords() {
        long id = publishedWith(record("_type", "notice", "_id", "n1", "text", "Look"));
        storeSections(id, """
                [{"_type":"notice","_id":"n1","text":" ","priority":"urgent"}]""");

        assertThatThrownBy(() -> revisions.unpublish("test-post", id)).isInstanceOfSatisfying(
                CmsValidationException.class, e -> assertThat(e.getErrors()).containsOnlyKeys("sections[0].text"));
    }

    /** The edit is from when the record class had a field more and a field less; it says the same as the live item. */
    @Test
    void setInPendingDropsAnEditWhoseRecordsDifferOnlyInTheirKeys() {
        long same = publishedWith(text("t1", "Hello"));
        long different = publishedWith(text("t1", "Hello"));
        long unread = publishedWith(text("t1", "Hello"));
        String edit = "{\"data\":{\"title\":\"x\",\"sections\":[{\"_type\":\"text\",\"_id\":\"t1\",%s}]}}";
        writeRevision(same, edit.formatted("\"heading\":\"Hello\",\"gone\":1"));
        writeRevision(different, edit.formatted("\"heading\":\"Bye\",\"gone\":1"));
        writeRevision(unread, edit.formatted("\"heading\":\"Hello\",\"tone\":\"LOUD\""));

        assertThat(revisions.setInPending(post(), "title", "Live", List.of(same, different, unread))).isEqualTo(3);

        assertThat(revisionRows(same)).isZero();
        assertThat(revisionRows(different)).isEqualTo(1);
        assertThat(revisionRows(unread)).isEqualTo(1);
    }
}
