package dev.aquilacms.cms.items;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.testhost.TestHostApplication;
import com.example.testhost.content.TestAuthor;
import com.example.testhost.content.TestAuthorLink;
import com.example.testhost.content.TestCategory;
import com.example.testhost.content.TestEvent;
import com.example.testhost.content.TestPost;
import com.example.testhost.content.TestGallerySection;
import com.example.testhost.content.TestPostSeo;
import com.example.testhost.content.TestSection;
import com.example.testhost.content.TestTextSection;
import dev.aquilacms.cms.controller.dto.LinkView;
import dev.aquilacms.cms.controller.dto.MediaView;
import dev.aquilacms.cms.items.values.ReadMode;
import dev.aquilacms.cms.model.MediaAsset;
import dev.aquilacms.cms.records.RawRecord;
import dev.aquilacms.cms.records.RecordList;
import dev.aquilacms.cms.service.CmsValidationException;
import dev.aquilacms.cms.types.CmsTypeDescriptor;
import dev.aquilacms.cms.types.CmsTypeRegistry;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * Runs the binder against the real registry, validator and H2. {@code @Transactional} makes each test roll back,
 * and inside it {@code em.persist} gives an entity its id at once (IDENTITY ids).
 */
@SpringBootTest(classes = TestHostApplication.class)
@Transactional
class ItemBinderIT {

    @Autowired ItemBinder binder;
    @Autowired CmsTypeRegistry types;
    @Autowired EntityManager em;

    private CmsTypeDescriptor postType() {
        return types.get("test-post");
    }

    private LoadedItem newPost() {
        return new LoadedItem(postType(), new TestPost(), Map.of());
    }

    private MediaAsset media(String filename) {
        MediaAsset a = new MediaAsset();
        a.setFilename(filename);
        a.setStoredPath("x/" + filename);
        a.setMimeType("image/png");
        a.setSizeBytes(1);
        a.setAltText("alt");
        em.persist(a);
        return a;
    }

    private TestAuthor author(String name) {
        TestAuthor a = new TestAuthor();
        a.setName(name);
        em.persist(a);
        return a;
    }

    private Map<String, Object> minimalForm() {
        Map<String, Object> form = new HashMap<>();
        form.put("title", "Hello");
        return form;
    }

    @Test
    void applyAndReadRoundTrip() {
        MediaAsset cover = media("cover.png");
        MediaAsset g1 = media("g1.png");
        MediaAsset g2 = media("g2.png");
        TestAuthor ann = author("Ann");
        TestAuthor bob = author("Bob");
        Map<String, Object> form = new HashMap<>();
        form.put("title", "Hello");
        form.put("summary", "Short");
        form.put("body", "<p>Hi <img data-cms-media=\"" + g1.getId() + "\"></p>");
        form.put("views", 5);
        form.put("rating", "4.50");
        form.put("featured", true);
        form.put("eventDate", "2026-01-02");
        form.put("happensAt", "2026-01-02T10:00:00+02:00");
        form.put("category", "DEV");
        form.put("author", ann.getId());
        form.put("cover", cover.getId());
        form.put("gallery", List.of(g2.getId(), g1.getId()));
        form.put("tags", List.of(" a ", "b"));
        form.put("related", List.of(bob.getId(), ann.getId()));
        form.put("metaDescription", "Meta");
        LoadedItem item = newPost();

        var richMedia = binder.apply(item, form, BindMode.STRICT);
        Map<String, Object> read = binder.read(item, ReadMode.ADMIN);

        assertThat(richMedia).containsExactly(g1.getId());
        assertThat(read.keySet()).containsExactlyElementsOf(postType().fields().stream().map(f -> f.name()).toList());
        assertThat(read).containsEntry("title", "Hello").containsEntry("summary", "Short")
                .containsEntry("views", 5).containsEntry("rating", new BigDecimal("4.50"))
                .containsEntry("featured", true).containsEntry("eventDate", "2026-01-02")
                .containsEntry("happensAt", "2026-01-02T08:00:00Z").containsEntry("category", "DEV")
                .containsEntry("tags", List.of("a", "b")).containsEntry("metaDescription", "Meta");
        assertThat((String) read.get("body")).contains("<p>Hi").contains("data-cms-media=\"" + g1.getId() + "\"");
        assertThat(read.get("author")).isEqualTo(new LinkView(ann.getId(), "Ann", null));
        assertThat(read.get("cover")).isEqualTo(new MediaView(cover.getId(),
                "/cms/media/" + cover.getId() + "/cover.png", "alt", null, null, "image/png"));
        assertThat((List<?>) read.get("gallery")).extracting(m -> ((MediaView) m).id())
                .containsExactly(g2.getId(), g1.getId());
        assertThat(read.get("related")).isEqualTo(List.of(new LinkView(bob.getId(), "Bob", null),
                new LinkView(ann.getId(), "Ann", null)));
        assertThat(binder.toRequest(item)).containsEntry("author", ann.getId()).containsEntry("category", "DEV")
                .containsEntry("gallery", List.of(g2.getId(), g1.getId()));
        assertThat(binder.title(item)).isEqualTo("Hello");
        assertThat(binder.title(ann)).isEqualTo("Ann");
        TestPost post = (TestPost) item.entity();
        assertThat(post.getCategory()).isEqualTo(TestCategory.DEV);
        assertThat(post.getEventDate()).isEqualTo(LocalDate.of(2026, 1, 2));
        assertThat(post.getHappensAt()).isEqualTo(Instant.parse("2026-01-02T08:00:00Z"));
    }

    @Test
    void requiredAndSizeErrors() {
        Map<String, Object> form = new HashMap<>();
        form.put("title", "");
        form.put("summary", "x".repeat(501));
        form.put("views", -1);

        assertThatThrownBy(() -> binder.apply(newPost(), form, BindMode.STRICT))
                .isInstanceOfSatisfying(CmsValidationException.class, e -> {
                    assertThat(e.getErrors()).containsOnlyKeys("title", "summary", "views");
                    assertThat(e.getErrors().get("summary")).contains("500");
                    assertThat(e.getErrors().values()).allSatisfy(m -> assertThat(m).isNotBlank());
                });
    }

    @Test
    void overLongBodyIsAFieldError() {
        Map<String, Object> form = minimalForm();
        form.put("body", "<p>" + "a".repeat(20001) + "</p>");

        assertThatThrownBy(() -> binder.apply(newPost(), form, BindMode.STRICT))
                .isInstanceOfSatisfying(CmsValidationException.class, e -> assertThat(e.getErrors())
                        .isEqualTo(Map.of("body", "must be at most 20000 characters")));
    }

    @Test
    void converterErrorsAndValidationErrorsComeTogether() {
        Map<String, Object> form = new HashMap<>();
        form.put("views", "abc");
        form.put("category", "news");

        assertThatThrownBy(() -> binder.apply(newPost(), form, BindMode.STRICT))
                .isInstanceOfSatisfying(CmsValidationException.class, e -> assertThat(e.getErrors())
                        .containsOnlyKeys("views", "category", "title")
                        .containsEntry("views", "must be a number")
                        .containsEntry("category", "must be one of: NEWS, DEV"));
    }

    @Test
    void unknownKeyRejected() {
        Map<String, Object> form = minimalForm();
        form.put("nope", 1);

        assertThatThrownBy(() -> binder.apply(newPost(), form, BindMode.STRICT))
                .isInstanceOfSatisfying(CmsValidationException.class,
                        e -> assertThat(e.getErrors()).isEqualTo(Map.of("nope", "unknown field")));
    }

    @Test
    void extensionCreatedOnlyWhenSet() {
        LoadedItem without = newPost();
        binder.apply(without, minimalForm(), BindMode.STRICT);
        assertThat(without.extensions()).isEmpty();

        LoadedItem with = newPost();
        Map<String, Object> form = minimalForm();
        form.put("metaDescription", "Meta");
        binder.apply(with, form, BindMode.STRICT);

        assertThat(with.extension(TestPostSeo.class)).hasValueSatisfying(ext -> {
            assertThat(((TestPostSeo) ext).getTarget()).isSameAs(with.entity());
            assertThat(((TestPostSeo) ext).getMetaDescription()).isEqualTo("Meta");
        });
    }

    @Test
    void extensionValuesAreValidatedAndClearable() {
        LoadedItem item = newPost();
        Map<String, Object> form = minimalForm();
        form.put("metaDescription", "m".repeat(161));

        assertThatThrownBy(() -> binder.apply(item, form, BindMode.STRICT))
                .isInstanceOfSatisfying(CmsValidationException.class,
                        e -> assertThat(e.getErrors()).containsOnlyKeys("metaDescription"));

        form.put("metaDescription", "ok");
        binder.apply(item, form, BindMode.STRICT);
        binder.apply(item, minimalForm(), BindMode.STRICT); // a missing key clears the value
        assertThat(binder.read(item, ReadMode.ADMIN)).containsEntry("metaDescription", null);
    }

    @Test
    void lenientSkipsBadValues() {
        TestPost post = new TestPost();
        post.setViews(3);
        LoadedItem item = new LoadedItem(postType(), post, Map.of());
        Map<String, Object> form = new HashMap<>();
        form.put("views", "abc");
        form.put("nope", 1);

        binder.apply(item, form, BindMode.LENIENT);

        assertThat(post.getViews()).isEqualTo(3);
    }

    @Test
    void internalNoteUntouched() {
        TestPost post = new TestPost();
        post.setInternalNote("keep");
        LoadedItem item = new LoadedItem(postType(), post, Map.of());
        Map<String, Object> form = minimalForm();
        form.put("internalNote", "hacked");

        assertThatThrownBy(() -> binder.apply(item, form, BindMode.STRICT))
                .isInstanceOfSatisfying(CmsValidationException.class,
                        e -> assertThat(e.getErrors()).isEqualTo(Map.of("internalNote", "unknown field")));
        form.remove("internalNote");
        binder.apply(item, form, BindMode.STRICT);

        assertThat(post.getInternalNote()).isEqualTo("keep");
        assertThat(binder.read(item, ReadMode.ADMIN)).doesNotContainKey("internalNote");
    }

    @Test
    void richTextInsideANestedRecordIsCleanedAndItsImagesReported() {
        MediaAsset image = media("inside.png");
        Map<String, Object> form = minimalForm();
        form.put("sections", List.of(Map.of("_type", "gallery", "captions", List.of(Map.of("body",
                "<p>Hi<script>bad()</script><img data-cms-media=\"" + image.getId() + "\"></p>")))));
        TestPost post = new TestPost();

        var richMedia = binder.apply(new LoadedItem(postType(), post, Map.of()), form, BindMode.STRICT);
        em.persist(post);
        em.flush();
        em.clear();

        assertThat(richMedia).containsExactly(image.getId());
        TestGallerySection stored = (TestGallerySection) em.find(TestPost.class, post.getId()).getSections().getFirst();
        assertThat(stored.getCaptions().getFirst().getBody())
                .contains("<p>Hi").contains("data-cms-media=\"" + image.getId() + "\"").doesNotContain("script");
    }

    @Test
    void errorsInsideRecordsAreKeyedByTheirPath() {
        Map<String, Object> form = new HashMap<>();
        form.put("sections", List.of(Map.of("_type", "text", "heading", 5),
                Map.of("_type", "gallery", "links", List.of(Map.of("label", "A")))));
        form.put("sources", "x");

        assertThatThrownBy(() -> binder.apply(newPost(), form, BindMode.STRICT))
                .isInstanceOfSatisfying(CmsValidationException.class, e -> assertThat(e.getErrors())
                        .containsOnlyKeys("title", "sections[0].heading", "sections[1].links[0].url", "sources")
                        .containsEntry("sections[0].heading", "must be text")
                        .containsEntry("sources", "must be a list of records"));
    }

    @Test
    void lenientSkipsABadValueInsideARecord() {
        LoadedItem item = newPost();
        Map<String, Object> form = minimalForm();
        form.put("sections", List.of(Map.of("_type", "text", "heading", "Kept", "tone", "NOPE")));

        binder.apply(item, form, BindMode.LENIENT);

        assertThat(((TestPost) item.entity()).getSections()).singleElement()
                .isInstanceOfSatisfying(TestTextSection.class, s -> {
                    assertThat(s.getHeading()).isEqualTo("Kept");
                    assertThat(s.getTone()).isNull();
                });
    }

    /** A rule on the class has no field to be about, so its path is empty. */
    @Test
    void aClassLevelRuleIsAValidationError() {
        TestEvent event = new TestEvent();
        event.setStartsOn(LocalDate.of(2026, 1, 2));
        event.setEndsOn(LocalDate.of(2026, 1, 1));

        assertThatThrownBy(() -> binder.validate(new LoadedItem(types.get("test-event"), event, Map.of())))
                .isInstanceOfSatisfying(CmsValidationException.class,
                        e -> assertThat(e.getErrors()).isEqualTo(Map.of("", "must end after it starts")));
    }

    /** The refused list was not set, so @Size would judge the old one, which nobody sent. */
    @Test
    void aRefusedListIsNotAlsoJudgedByItsOldValue() {
        TestEvent event = new TestEvent();
        event.setLinks(List.of(new TestAuthorLink(), new TestAuthorLink(), new TestAuthorLink())); // one too many

        assertThatThrownBy(() -> binder.apply(new LoadedItem(types.get("test-event"), event, Map.of()),
                Map.of("links", List.of(Map.of("label", "A", "url", 5))), BindMode.STRICT))
                .isInstanceOfSatisfying(CmsValidationException.class,
                        e -> assertThat(e.getErrors()).isEqualTo(Map.of("links[0].url", "must be text")));
    }

    /** Without an _id the duplicate check can't tell; every stored record may still be sent back only once. */
    @Test
    void anUnreadRecordWithoutAnIdIsAcceptedAsOftenAsItIsStored() {
        TestPost post = new TestPost();
        RecordList<TestSection> stored = new RecordList<>();
        Map<String, Object> gone = Map.of("_type", "gone", "n", 1);
        stored.addUnread(new RawRecord("gone", null, null, gone));
        stored.addUnread(new RawRecord("gone", null, null, gone));
        post.setSections(stored);
        LoadedItem item = new LoadedItem(postType(), post, Map.of());
        Map<String, Object> form = minimalForm();
        form.put("sections", List.of(gone, gone, gone));

        // The pending edit holds the same two, which doesn't make them four.
        assertThatThrownBy(() -> binder.apply(item, form, BindMode.STRICT, Map.of("sections", List.of(gone, gone))))
                .isInstanceOfSatisfying(CmsValidationException.class, e -> assertThat(e.getErrors())
                        .isEqualTo(Map.of("sections[2]", "unknown record type 'gone'")));
        form.put("sections", List.of(gone, gone));
        binder.apply(item, form, BindMode.STRICT);
        assertThat(((RecordList<?>) post.getSections()).unread()).hasSize(2);
    }

    @Test
    void anExtensionClassCanHoldARepeater() {
        Map<String, Object> form = minimalForm();
        form.put("sources", List.of(Map.of("label", "Site", "url", "https://e.org")));
        LoadedItem item = newPost();

        binder.apply(item, form, BindMode.STRICT);
        em.persist(item.entity());
        item.extensions().forEach(em::persist);
        em.flush();
        em.clear();

        TestPostSeo seo = em.find(TestPostSeo.class, item.entity().getId());
        assertThat(seo.getSources()).extracting(TestAuthorLink::getUrl).containsExactly("https://e.org");
        LoadedItem loaded = new LoadedItem(postType(), em.find(TestPost.class, item.entity().getId()),
                Map.of(TestPostSeo.class, seo));
        assertThat(binder.read(loaded, ReadMode.ADMIN).get("sources")).isEqualTo(List.of(Map.of(
                "_type", "test-author-link", "_id", seo.getSources().getFirst().getRecordId(),
                "label", "Site", "url", "https://e.org")));
    }
}
