package dev.aquilacms.cms.items;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.testhost.TestHostApplication;
import com.example.testhost.content.TestAuthor;
import com.example.testhost.content.TestPost;
import dev.aquilacms.cms.content.PublicationStatus;
import dev.aquilacms.cms.controller.dto.ItemRequest;
import dev.aquilacms.cms.model.MediaAsset;
import dev.aquilacms.cms.repository.CmsMediaAssetRepository;
import dev.aquilacms.cms.service.CmsNotFoundException;
import dev.aquilacms.cms.service.CmsValidationException;
import dev.aquilacms.cms.service.MediaService;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Not {@code @Transactional}: each service call must commit on its own, as it does behind an HTTP request, so the
 * assertions read the committed rows with plain SQL. The tables are shared with other ITs, so every test uses a
 * unique title token instead of assuming empty tables.
 */
@SpringBootTest(classes = TestHostApplication.class)
class ItemServiceIT {

    @Autowired ItemService service;
    @Autowired JdbcTemplate jdbc;
    @Autowired CmsMediaAssetRepository mediaRepo;
    @Autowired MediaService mediaService;

    private static String token() {
        // Letters only, and still unique: each hex digit becomes its own letter (0-9 -> g-p). Turning every digit into
        // the same "x" made two tokens equal now and then, and these ITs share one database.
        return UUID.randomUUID().toString().replace("-", "").substring(0, 12).chars()
                .map(c -> Character.isDigit(c) ? 'g' + (c - '0') : c)
                .collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append).toString();
    }

    private static ItemRequest req(String slug, String title) {
        Map<String, Object> data = new HashMap<>();
        data.put("title", title);
        return new ItemRequest(slug, data);
    }

    private static TestPost post(LoadedItem i) {
        return (TestPost) i.entity();
    }

    @Test
    void createPostIsDraftWithGeneratedSlug() {
        String t = token();
        LoadedItem first = service.create("test-post", req(null, "Café déjà vu " + t));
        LoadedItem second = service.create("test-post", req("", "Café déjà vu " + t));

        assertThat(post(first).getPublication().getStatus()).isEqualTo(PublicationStatus.DRAFT);
        assertThat(post(first).getPublication().getSlug()).isEqualTo("cafe-deja-vu-" + t);
        assertThat(post(second).getPublication().getSlug()).isEqualTo("cafe-deja-vu-" + t + "-2");
        assertThat(jdbc.queryForObject("select slug from test_post where id = ?", String.class, first.entity().getId()))
                .isEqualTo("cafe-deja-vu-" + t);
    }

    @Test
    void explicitSlugCollisionIs400() {
        String slug = "taken-" + token();
        service.create("test-post", req(slug, "One"));

        assertThatThrownBy(() -> service.create("test-post", req(slug, "Two")))
                .isInstanceOfSatisfying(CmsValidationException.class,
                        e -> assertThat(e.getErrors()).containsEntry("slug", "already in use"));
        assertThatThrownBy(() -> service.create("test-post", req("Not A Slug", "Three")))
                .isInstanceOfSatisfying(CmsValidationException.class,
                        e -> assertThat(e.getErrors()).containsEntry("slug", "invalid"));
        assertThat(jdbc.queryForObject("select count(*) from test_post where slug = ?", Integer.class, slug)).isEqualTo(1);
    }

    @Test
    void slugIgnoredForNonPublishable() {
        Map<String, Object> data = new HashMap<>();
        data.put("name", "Ann " + token());

        LoadedItem created = service.create("test-author", new ItemRequest("whatever-slug", data));

        assertThat(created.entity()).isInstanceOf(TestAuthor.class);
        assertThat(created.entity().getId()).isNotNull();
    }

    @Test
    void updateDraftWritesRow() throws InterruptedException {
        String t = token();
        LoadedItem created = service.create("test-post", req(null, "Before " + t));
        long id = created.entity().getId();
        var before = created.entity().getUpdatedAt();
        Thread.sleep(5);

        LoadedItem updated = service.update("test-post", id, req(null, "After " + t));

        assertThat(jdbc.queryForObject("select title from test_post where id = ?", String.class, id))
                .isEqualTo("After " + t);
        assertThat(updated.entity().getUpdatedAt()).isAfter(before);
        // The slug did not follow the title.
        assertThat(post(updated).getPublication().getSlug()).isEqualTo("before-" + t);

        service.update("test-post", id, req("renamed-" + t, "After " + t));
        assertThat(jdbc.queryForObject("select slug from test_post where id = ?", String.class, id))
                .isEqualTo("renamed-" + t);
    }

    @Test
    void invalidUpdateChangesNothing() {
        LoadedItem created = service.create("test-post", req(null, "Keep " + token()));
        long id = created.entity().getId();

        assertThatThrownBy(() -> service.update("test-post", id, req(null, "")))
                .isInstanceOf(CmsValidationException.class);

        assertThat(jdbc.queryForObject("select title from test_post where id = ?", String.class, id))
                .startsWith("Keep ");
    }

    @Test
    void extensionSavedWithItem() {
        Map<String, Object> data = new HashMap<>();
        data.put("title", "Seo " + token());
        data.put("metaDescription", "Meta");
        LoadedItem created = service.create("test-post", new ItemRequest(null, data));
        long id = created.entity().getId();

        assertThat(jdbc.queryForObject("select meta_description from test_post_seo where id = ?", String.class, id))
                .isEqualTo("Meta");

        data.put("metaDescription", "Changed");
        service.update("test-post", id, new ItemRequest(null, data));
        assertThat(jdbc.queryForObject("select meta_description from test_post_seo where id = ?", String.class, id))
                .isEqualTo("Changed");

        // An item created without extension data has no extension row until an update sets one.
        LoadedItem plain = service.create("test-post", req(null, "Plain " + token()));
        assertThat(jdbc.queryForObject("select count(*) from test_post_seo where id = ?", Integer.class,
                plain.entity().getId())).isZero();
        Map<String, Object> withMeta = new HashMap<>();
        withMeta.put("title", "Plain");
        withMeta.put("metaDescription", "Late");
        service.update("test-post", plain.entity().getId(), new ItemRequest(null, withMeta));
        assertThat(jdbc.queryForObject("select meta_description from test_post_seo where id = ?", String.class,
                plain.entity().getId())).isEqualTo("Late");
    }

    @Test
    void richTextMediaRecorded() {
        MediaAsset asset = new MediaAsset();
        asset.setFilename("m.png");
        asset.setStoredPath("x/" + token() + ".png");
        asset.setMimeType("image/png");
        asset.setSizeBytes(1);
        long media = mediaRepo.save(asset).getId();
        Map<String, Object> data = new HashMap<>();
        data.put("title", "Rich " + token());
        data.put("body", "<p><img data-cms-media=\"" + media + "\"></p>");
        long id = service.create("test-post", new ItemRequest(null, data)).entity().getId();

        List<Map<String, Object>> rows = jdbc.queryForList("""
                select source_type, source_id, target_type, target_id, kind from cms_reference
                where source_type = 'test-post' and source_id = ?""", id);
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0)).containsEntry("TARGET_TYPE", "cms-media").containsEntry("TARGET_ID", media)
                .containsEntry("KIND", "RICH_TEXT");

        // The media library can say which item uses the file, by title.
        assertThat(mediaService.usage(media)).singleElement().satisfies(u -> {
            assertThat(u.typeApiId()).isEqualTo("test-post");
            assertThat(u.itemId()).isEqualTo(id);
            assertThat(u.title()).startsWith("Rich ");
            assertThat(u.via()).isEqualTo("rich text");
        });

        data.put("body", "<p>none</p>");
        service.update("test-post", id, new ItemRequest(null, data));
        assertThat(jdbc.queryForObject("select count(*) from cms_reference where source_type = 'test-post' and source_id = ?",
                Integer.class, id)).isZero();
    }

    @Test
    void unknownTypeIs404() {
        assertThatThrownBy(() -> service.create("nope", req(null, "x"))).isInstanceOf(CmsNotFoundException.class);
        assertThatThrownBy(() -> service.update("nope", 1, req(null, "x"))).isInstanceOf(CmsNotFoundException.class);
    }

    @Test
    void unknownIdIs404() {
        assertThatThrownBy(() -> service.update("test-post", 999_999_999L, req(null, "x")))
                .isInstanceOf(CmsNotFoundException.class)
                .hasMessage("test-post #999999999 not found");
    }
}
