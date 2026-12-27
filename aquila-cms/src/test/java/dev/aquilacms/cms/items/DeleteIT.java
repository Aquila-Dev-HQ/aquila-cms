package dev.aquilacms.cms.items;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.testhost.TestHostApplication;
import com.example.testhost.content.TestPlainMark;
import com.example.testhost.content.TestPlainStamp;
import com.example.testhost.content.TestPost;
import dev.aquilacms.cms.content.PublicationStatus;
import dev.aquilacms.cms.controller.dto.ItemRequest;
import dev.aquilacms.cms.model.MediaAsset;
import dev.aquilacms.cms.repository.CmsMediaAssetRepository;
import dev.aquilacms.cms.service.CmsConflictException;
import dev.aquilacms.cms.service.CmsValidationException;
import dev.aquilacms.cms.service.MediaService;
import dev.aquilacms.cms.service.MediaService.MediaUsage;
import jakarta.persistence.EntityManager;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Trash, restore and permanent delete with "in use" checks. Not {@code @Transactional}: every
 * service call commits like a real request. The tables are shared with other ITs, so each test only looks at rows it
 * created (unique titles, ids it holds).
 */
@SpringBootTest(classes = TestHostApplication.class)
class DeleteIT {

    @Autowired ItemService items;
    @Autowired RevisionService revisions;
    @Autowired MediaService mediaService;
    @Autowired CmsMediaAssetRepository mediaRepo;
    @Autowired JdbcTemplate jdbc;
    @Autowired dev.aquilacms.cms.types.CmsTypeRegistry types;
    @Autowired EntityManager em;
    @Autowired TransactionTemplate tx;

    private static String token() {
        // Letters only, and still unique: each hex digit becomes its own letter (0-9 -> g-p). Turning every digit into
        // the same "x" made two tokens equal now and then, and these ITs share one database.
        return UUID.randomUUID().toString().replace("-", "").substring(0, 12).chars()
                .map(c -> Character.isDigit(c) ? 'g' + (c - '0') : c)
                .collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append).toString();
    }

    private static Map<String, Object> data(String key, Object value, String title) {
        Map<String, Object> d = new HashMap<>();
        d.put("title", title);
        if (key != null) {
            d.put(key, value);
        }
        return d;
    }

    private long post(String title) {
        return items.create("test-post", new ItemRequest(null, data(null, null, title))).entity().getId();
    }

    private long publishedPost(String title) {
        long id = post(title);
        revisions.publish("test-post", id);
        return id;
    }

    private long author(String name) {
        return items.create("test-author", new ItemRequest(null, Map.of("name", name))).entity().getId();
    }

    private long media() {
        MediaAsset a = new MediaAsset();
        a.setFilename("m-" + token() + ".png");
        a.setStoredPath("x/" + token() + ".png");
        a.setMimeType("image/png");
        a.setSizeBytes(1);
        return mediaRepo.save(a).getId();
    }

    private void comment(long postId) {
        jdbc.update("insert into test_comment (created_at, updated_at, post_id, text) values (now(), now(), ?, 'hi')",
                postId);
    }

    private int count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Integer.class, args);
    }

    @Test
    void trashAndRestore() {
        long id = publishedPost("Trash me " + token());

        items.trash("test-post", id);
        assertThat(jdbc.queryForObject("select deleted_at from test_post where id = ?", Object.class, id)).isNotNull();
        assertThat(jdbc.queryForObject("select status from test_post where id = ?", String.class, id))
                .isEqualTo("PUBLISHED");

        LoadedItem restored = items.restore("test-post", id);
        assertThat(jdbc.queryForObject("select deleted_at from test_post where id = ?", Object.class, id)).isNull();
        assertThat(((TestPost) restored.entity()).getPublication().getStatus()).isEqualTo(PublicationStatus.PUBLISHED);
    }

    @Test
    void trashKeepsRevision() {
        long id = publishedPost("Has edit " + token());
        items.update("test-post", id, new ItemRequest(null, data("summary", "pending", "Has edit " + token())));
        assertThat(count("select count(*) from cms_revision where entity_type = 'test-post' and entity_id = ?", id))
                .isEqualTo(1);

        items.trash("test-post", id);

        assertThat(count("select count(*) from cms_revision where entity_type = 'test-post' and entity_id = ?", id))
                .isEqualTo(1);
        assertThat(revisions.pending(types.get("test-post"), id)).isPresent();
    }

    @Test
    void trashedSlugStillTaken() {
        String slug = "kept-" + token();
        long id = items.create("test-post", new ItemRequest(slug, data(null, null, "Slug holder"))).entity().getId();
        items.trash("test-post", id);

        assertThatThrownBy(() -> items.create("test-post", new ItemRequest(slug, data(null, null, "Other"))))
                .isInstanceOfSatisfying(CmsValidationException.class,
                        e -> assertThat(e.getErrors()).containsEntry("slug", "already in use"));
    }

    @Test
    void permanentDeleteRequiresTrashFirst() {
        long id = post("Not trashed " + token());

        assertThatThrownBy(() -> items.delete("test-post", id, true)).isInstanceOf(CmsConflictException.class)
                .hasMessage("move it to the trash first");
        assertThat(count("select count(*) from test_post where id = ?", id)).isEqualTo(1);

        items.delete("test-post", id, false); // not permanent: moves to the trash
        assertThat(count("select count(*) from test_post where id = ? and deleted_at is not null", id)).isEqualTo(1);
        items.delete("test-post", id, true);
        assertThat(count("select count(*) from test_post where id = ?", id)).isZero();
    }

    @Test
    void deleteBlockedByUnmanagedReference() {
        String title = "Commented " + token();
        long id = post(title);
        comment(id);
        comment(id);
        items.trash("test-post", id);

        assertThatThrownBy(() -> items.delete("test-post", id, true)).isInstanceOf(CmsConflictException.class)
                .hasMessage("Can't delete " + title + ": 2 test comments refer to it.");
        assertThat(count("select count(*) from test_post where id = ?", id)).isEqualTo(1);
    }

    @Test
    void deleteBlockedByPendingLink() {
        long authorId = author("Linked " + token());
        long postId = publishedPost("Links author " + token());
        items.update("test-post", postId, new ItemRequest(null, data("author", authorId, "Links author " + token())));

        items.trash("test-author", authorId);
        assertThatThrownBy(() -> items.delete("test-author", authorId, true)).isInstanceOf(CmsConflictException.class)
                .hasMessageContaining("1 pending edit");
        assertThat(count("select count(*) from test_author where id = ?", authorId)).isEqualTo(1);
    }

    @Test
    void deleteBlockedByFieldLink() {
        long authorId = author("Field " + token());
        Map<String, Object> d = data("author", authorId, "By field " + token());
        items.create("test-post", new ItemRequest(null, d));
        items.trash("test-author", authorId);

        assertThatThrownBy(() -> items.delete("test-author", authorId, true)).isInstanceOf(CmsConflictException.class)
                .hasMessageContaining("1 test post refers to it");
    }

    @Test
    void deleteRemovesExtensionAndRevisionAndReferences() {
        long m = media();
        long authorId = author("Pending " + token());
        Map<String, Object> d = data("body", "<p><img data-cms-media=\"" + m + "\"></p>", "Gone " + token());
        d.put("metaDescription", "seo");
        long id = items.create("test-post", new ItemRequest(null, d)).entity().getId();
        revisions.publish("test-post", id);
        d.put("author", authorId); // a pending edit that links an author and still embeds the image
        items.update("test-post", id, new ItemRequest(null, d));
        assertThat(count("select count(*) from cms_reference where source_type = 'test-post' and source_id = ?", id))
                .isGreaterThan(0);

        items.trash("test-post", id);
        items.delete("test-post", id, true);

        assertThat(count("select count(*) from test_post where id = ?", id)).isZero();
        assertThat(count("select count(*) from test_post_seo where id = ?", id)).isZero();
        assertThat(count("select count(*) from cms_revision where entity_type = 'test-post' and entity_id = ?", id))
                .isZero();
        assertThat(count("select count(*) from cms_reference where source_type = 'test-post' and source_id = ?", id))
                .isZero();
        // ...so the author and the image are free again.
        items.trash("test-author", authorId);
        items.delete("test-author", authorId, true);
        mediaService.delete(m);
    }

    @Test
    void extensionNeverBlocks() {
        Map<String, Object> d = data("metaDescription", "seo only", "Has seo " + token());
        long id = items.create("test-post", new ItemRequest(null, d)).entity().getId();
        assertThat(count("select count(*) from test_post_seo where id = ?", id)).isEqualTo(1);

        items.trash("test-post", id);
        items.delete("test-post", id, true); // the seo row refers to the post through its @MapsId field, but isn't a blocker

        assertThat(count("select count(*) from test_post where id = ?", id)).isZero();
    }

    @Test
    void mediaInUseByFieldRichTextOrRevisionCannotBeDeleted() {
        // 1. A media field (cover) on a live row.
        long byField = media();
        items.create("test-post", new ItemRequest(null, data("cover", byField, "Cover " + token())));
        // 2. An image embedded in rich text.
        long byRichText = media();
        items.create("test-post", new ItemRequest(null,
                data("body", "<p><img data-cms-media=\"" + byRichText + "\"></p>", "Rich " + token())));
        // 3. A pending edit of a published post.
        long byRevision = media();
        long live = publishedPost("Pending cover " + token());
        items.update("test-post", live, new ItemRequest(null, data("cover", byRevision, "Pending cover " + token())));

        for (long[] c : new long[][] {{byField}, {byRichText}, {byRevision}}) {
            assertThatThrownBy(() -> mediaService.delete(c[0])).isInstanceOf(CmsConflictException.class)
                    .hasMessageStartingWith("Can't delete m-");
        }
        assertThat(mediaService.usage(byField)).extracting(MediaUsage::via).containsExactly("field");
        assertThat(mediaService.usage(byRichText)).extracting(MediaUsage::via).containsExactly("rich text");
        List<MediaUsage> pending = mediaService.usage(byRevision);
        assertThat(pending).singleElement().satisfies(u -> {
            assertThat(u.via()).isEqualTo("pending edit");
            assertThat(u.typeApiId()).isEqualTo("test-post");
            assertThat(u.itemId()).isEqualTo(live);
            assertThat(u.title()).startsWith("Pending cover ");
        });
    }

    /** A post whose one section is this record. */
    private long postWithSection(String title, Map<String, Object> section) {
        return items.create("test-post", new ItemRequest(null, data("sections", List.of(section), title)))
                .entity().getId();
    }

    private int recordRows(long postId) {
        return count("select count(*) from cms_reference where source_type = 'test-post' and source_id = ?"
                + " and kind = 'RECORD'", postId);
    }

    @Test
    void mediaInARecordBlocksDeletion() {
        long m = media();
        String title = "Gallery " + token();
        long id = postWithSection(title, Map.of("_type", "gallery", "images", List.of(m)));

        assertThatThrownBy(() -> mediaService.delete(m)).isInstanceOf(CmsConflictException.class)
                .hasMessageStartingWith("Can't delete m-").hasMessageEndingWith(": 1 test post refers to it.");
        assertThat(mediaService.usage(m)).containsExactly(new MediaUsage("test-post", id, title, "a list field"));

        items.update("test-post", id, new ItemRequest(null, data("sections", List.of(), title)));
        mediaService.delete(m);
    }

    @Test
    void linkInARecordBlocksDeletion() {
        String name = "Photographer " + token();
        long authorId = author(name);
        long id = postWithSection("By " + token(), Map.of("_type", "gallery", "photographer", authorId));
        items.trash("test-author", authorId);

        assertThatThrownBy(() -> items.delete("test-author", authorId, true)).isInstanceOf(CmsConflictException.class)
                .hasMessage("Can't delete " + name + ": 1 test post refers to it.");

        items.update("test-post", id, new ItemRequest(null, data("sections", List.of(), "By nobody")));
        items.delete("test-author", authorId, true);
    }

    /** Through a record in the live item, and in a pending edit: neither may keep the item from being deleted. */
    @Test
    void anItemLinkingToItselfCanBeDeleted() {
        String title = "Self " + token();
        long id = publishedPost(title);
        Map<String, Object> d = data("sections", List.of(Map.of("_type", "notice", "text", "Me", "about", id)), title);
        items.update("test-post", id, new ItemRequest(null, d));
        revisions.publish("test-post", id);
        d.put("summary", "edited");
        items.update("test-post", id, new ItemRequest(null, d));
        assertThat(jdbc.queryForList("select kind from cms_reference where target_type = 'test-post' and target_id = ?",
                String.class, id)).containsExactlyInAnyOrder("RECORD", "REVISION");
        // Another item that links to it still blocks.
        long other = postWithSection("Other " + token(), Map.of("_type", "notice", "text", "It", "about", id));
        items.trash("test-post", id);
        assertThatThrownBy(() -> items.delete("test-post", id, true)).isInstanceOf(CmsConflictException.class)
                .hasMessage("Can't delete " + title + ": 1 test post refers to it.");
        items.trash("test-post", other);
        items.delete("test-post", other, true);

        items.delete("test-post", id, true);

        assertThat(count("select count(*) from test_post where id = ?", id)).isZero();
    }

    @Test
    void deletingTheItemRemovesItsRecordRows() {
        long m = media();
        long id = postWithSection("Gone " + token(), Map.of("_type", "gallery", "images", List.of(m)));
        assertThat(recordRows(id)).isEqualTo(1);

        items.trash("test-post", id);
        assertThatThrownBy(() -> mediaService.delete(m)).isInstanceOf(CmsConflictException.class); // it can be restored
        items.delete("test-post", id, true);

        assertThat(recordRows(id)).isZero();
        mediaService.delete(m);
    }

    @Test
    void mediaHeldByAnExtensionIsUsedByTheItem() {
        String title = "Og " + token();
        long m = media();
        long id = items.create("test-post", new ItemRequest(null, data("ogImage", m, title))).entity().getId();

        // The reference is in test_post_seo, but it is the post's: its type, title and editor link.
        assertThat(mediaService.usage(m)).singleElement().satisfies(u -> {
            assertThat(u.typeApiId()).isEqualTo("test-post");
            assertThat(u.itemId()).isEqualTo(id);
            assertThat(u.title()).isEqualTo(title);
            assertThat(u.via()).isEqualTo("field");
        });
        assertThatThrownBy(() -> mediaService.delete(m)).isInstanceOf(CmsConflictException.class)
                .hasMessageEndingWith(": 1 test post refers to it.");
    }

    @Test
    void orphanReferenceRowsDoNotBlock() {
        // As if a site deleted posts through its own repository: their cms_reference rows outlive them. One names a
        // row that no longer exists, the other a type the code no longer has.
        long m = media();
        long gone = 1_000_000_000L + Math.abs(UUID.randomUUID().getMostSignificantBits() % 1_000_000L);
        jdbc.update("insert into cms_reference (source_type, source_id, target_type, target_id, kind) "
                + "values ('test-post', ?, 'cms-media', ?, 'RICH_TEXT')", gone, m);
        jdbc.update("insert into cms_reference (source_type, source_id, target_type, target_id, kind) "
                + "values ('no-such-type', 1, 'cms-media', ?, 'REVISION')", m);

        assertThat(mediaService.usage(m)).isEmpty();
        mediaService.delete(m);
        assertThat(mediaRepo.findById(m)).isEmpty();
        jdbc.update("delete from cms_reference where target_type = 'cms-media' and target_id = ?", m);
    }

    @Test
    void inverseOneToOneDoesNotBlock() {
        long id = plain("Badged " + token());
        jdbc.update("insert into test_plain_badge (created_at, updated_at) values (now(), now())");
        long badge = jdbc.queryForObject("select max(id) from test_plain_badge", Long.class);
        jdbc.update("update test_plain set badge_id = ? where id = ?", badge, id);

        // The badge's @OneToOne(mappedBy) side holds no key: the plain item holds badge_id, so nothing blocks.
        items.delete("test-plain", id, true);

        assertThat(count("select count(*) from test_plain where id = ?", id)).isZero();
        assertThat(count("select count(*) from test_plain_badge where id = ?", badge)).isEqualTo(1);
    }

    @Test
    void eagerInverseOneToOneIsClearedInMemory() {
        long id = plain("Stamped " + token());
        long stamp = stampFor(id);

        // A request of its own: the item is loaded with its stamp (EAGER), whose inverse side points back at it.
        items.delete("test-plain", id, true);

        assertThat(count("select count(*) from test_plain where id = ?", id)).isZero();
        assertThat(count("select count(*) from test_plain_stamp where id = ?", stamp)).isEqualTo(1);
    }

    @Test
    void eagerInverseOneToOneLoadedEarlierInTheTransactionIsCleared() {
        long id = plain("Stamped early " + token());
        long stamp = stampFor(id);

        // The stamp is already in the persistence context when the delete runs (as when a site's own code loaded it
        // in the same transaction): afterwards its in-memory field no longer points at the deleted item.
        TestPlainStamp loaded = tx.execute(status -> {
            TestPlainStamp s = em.find(TestPlainStamp.class, stamp);
            assertThat(s.getPlain().getId()).isEqualTo(id);
            items.delete("test-plain", id, true);
            assertThat(s.getPlain()).isNull();
            return s;
        });

        assertThat(loaded.getPlain()).isNull();
        assertThat(count("select count(*) from test_plain where id = ?", id)).isZero();
        assertThat(count("select count(*) from test_plain_stamp where id = ?", stamp)).isEqualTo(1);
    }

    @Test
    void inverseOneToOneOnAnEntityWhoseIdIsNotNamedIdDoesNotBreakTheDelete() {
        long id = plain("Carded " + token());
        // The card's identifier is card_key; its "id" is an ordinary column holding text.
        jdbc.update("insert into test_plain_card (id) values ('not-the-key')");
        long card = jdbc.queryForObject("select max(card_key) from test_plain_card", Long.class);
        jdbc.update("update test_plain set card_key = ? where id = ?", card, id);

        items.delete("test-plain", id, true);

        assertThat(count("select count(*) from test_plain where id = ?", id)).isZero();
        assertThat(count("select count(*) from test_plain_card where card_key = ?", card)).isEqualTo(1);
    }

    @Test
    void inverseOneToOneInheritedFromAMappedSuperclassIsCleared() {
        long id = plain("Marked " + token());
        jdbc.update("insert into test_plain_mark (created_at, updated_at) values (now(), now())");
        long mark = jdbc.queryForObject("select max(id) from test_plain_mark", Long.class);
        jdbc.update("update test_plain set mark_id = ? where id = ?", mark, id);

        TestPlainMark loaded = tx.execute(status -> {
            TestPlainMark m = em.find(TestPlainMark.class, mark);
            assertThat(m.getPlain().getId()).isEqualTo(id);
            items.delete("test-plain", id, true);
            return m;
        });

        assertThat(loaded.getPlain()).isNull();
        assertThat(count("select count(*) from test_plain where id = ?", id)).isZero();
        assertThat(count("select count(*) from test_plain_mark where id = ?", mark)).isEqualTo(1);
    }

    /** A new stamp row, linked from the plain item's stamp_id. */
    private long stampFor(long plainId) {
        jdbc.update("insert into test_plain_stamp (created_at, updated_at) values (now(), now())");
        long stamp = jdbc.queryForObject("select max(id) from test_plain_stamp", Long.class);
        jdbc.update("update test_plain set stamp_id = ? where id = ?", stamp, plainId);
        return stamp;
    }

    @Test
    void mediaUnusedCanBeDeleted() {
        long m = media();
        mediaService.delete(m);
        assertThat(mediaRepo.findById(m)).isEmpty();
    }

    private long plain(String label) {
        return items.create("test-plain", new ItemRequest(null, Map.of("label", label))).entity().getId();
    }

    @Test
    void trashOfTypeWithoutTrashIs409() {
        long id = plain("No trash " + token());

        assertThatThrownBy(() -> items.trash("test-plain", id)).isInstanceOf(CmsConflictException.class);
        items.delete("test-plain", id, true); // no trash for this type: permanent straight away
        assertThat(count("select count(*) from test_plain where id = ?", id)).isZero();
    }

    @Test
    void foreignKeyTheMetamodelCannotSeeGivesStillInUse() {
        long id = post("Pinned " + token());
        jdbc.update("insert into test_post_pin (post_id) values (?)", id);
        items.trash("test-post", id);

        assertThatThrownBy(() -> items.delete("test-post", id, true)).isInstanceOf(CmsConflictException.class)
                .hasMessage("still in use");
        assertThat(count("select count(*) from test_post where id = ?", id)).isEqualTo(1);

        jdbc.update("delete from test_post_pin where post_id = ?", id);
        items.delete("test-post", id, true);
        assertThat(count("select count(*) from test_post where id = ?", id)).isZero();
    }

    @Test
    void onDeleteCascadeReferenceDoesNotBlock() {
        long id = post("Noted " + token());
        jdbc.update("insert into test_note (created_at, updated_at, post_id) values (now(), now(), ?)", id);
        items.trash("test-post", id);

        items.delete("test-post", id, true);

        assertThat(count("select count(*) from test_post where id = ?", id)).isZero();
        assertThat(count("select count(*) from test_note where post_id = ?", id)).isZero();
    }

    @Test
    void ownCascadesDoNotBlock() {
        long id = plain("Parent " + token());
        jdbc.update("insert into test_plain_child (created_at, updated_at, plain_id) values (now(), now(), ?)", id);
        jdbc.update("insert into test_plain_sheet (created_at, updated_at, plain_id) values (now(), now(), ?)", id);

        items.delete("test-plain", id, true);

        assertThat(count("select count(*) from test_plain where id = ?", id)).isZero();
        assertThat(count("select count(*) from test_plain_child where plain_id = ?", id)).isZero();
        assertThat(count("select count(*) from test_plain_sheet where plain_id = ?", id)).isZero();
    }
}
