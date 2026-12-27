package dev.aquilacms.cms.items;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.testhost.TestHostApplication;
import com.example.testhost.content.TestAuthor;
import com.example.testhost.content.TestCategory;
import com.example.testhost.content.TestPost;
import com.example.testhost.content.TestPostSeo;
import dev.aquilacms.cms.content.PublicationStatus;
import dev.aquilacms.cms.service.CmsValidationException;
import dev.aquilacms.cms.types.CmsFieldDescriptor;
import dev.aquilacms.cms.types.CmsTypeDescriptor;
import dev.aquilacms.cms.types.CmsTypeRegistry;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Seeds six posts once, then queries them. The H2 database is shared with other ITs, so every post carries a tag that
 * only this class uses and every query filters on it ({@code tags=<scope>}): assertions only ever see our rows.
 *
 * <pre>
 *   id   title    status     cat   author  views  featured  seo meta     notes
 *   p1   Alpha    PUBLISHED  NEWS  Alice   10     true      zeta meta    tag red
 *   p2   Bravo    PUBLISHED  DEV   Bob     30     false     alpha meta   tag blue
 *   p3   Charlie  PUBLISHED  NEWS  Alice   20     true      mid meta     tag red
 *   p4   Delta    DRAFT      DEV   Bob     5      -         -
 *   p5   Echo     DRAFT      NEWS  Alice   15     -         -
 *   p6   Foxtrot  PUBLISHED  -     -       -      -         -            in the trash
 * </pre>
 */
@SpringBootTest(classes = TestHostApplication.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ItemSearchIT {

    @Autowired ItemSearch search;
    @Autowired CmsTypeRegistry types;
    @Autowired EntityManager em;
    @Autowired PlatformTransactionManager txManager;

    private final String scope = "scope-" + UUID.randomUUID();
    private long p1, p2, p3, p4, p5, p6;
    private long alice, bob;

    @BeforeAll
    void seed() {
        new TransactionTemplate(txManager).executeWithoutResult(s -> {
            TestAuthor a = author("Alice " + scope);
            TestAuthor b = author("Bob " + scope);
            alice = a.getId();
            bob = b.getId();
            Instant t0 = Instant.parse("2026-06-01T00:00:00Z");
            p1 = post("Alpha", true, t0.plusSeconds(1), TestCategory.NEWS, a, 10, true, "2026-01-01", "red", "zeta meta");
            p2 = post("Bravo", true, t0.plusSeconds(2), TestCategory.DEV, b, 30, false, "2026-02-01", "blue", "alpha meta");
            p3 = post("Charlie", true, t0.plusSeconds(3), TestCategory.NEWS, a, 20, true, "2026-03-01", "red", "mid meta");
            p4 = post("Delta", false, null, TestCategory.DEV, b, 5, null, null, null, null);
            p5 = post("Echo", false, null, TestCategory.NEWS, a, 15, null, null, null, null);
            TestPost trashed = em.find(TestPost.class, post("Foxtrot", true, t0.plusSeconds(6), null, null, null, null, null, null, null));
            trashed.getSoftDeletion().setDeletedAt(Instant.now());
            p6 = trashed.getId();
        });
    }

    private TestAuthor author(String name) {
        TestAuthor a = new TestAuthor();
        a.setName(name);
        em.persist(a);
        return a;
    }

    private long post(String title, boolean published, Instant publishedAt, TestCategory category, TestAuthor author,
            Integer views, Boolean featured, String eventDate, String extraTag, String meta) {
        TestPost p = new TestPost();
        p.setTitle(title);
        p.setCategory(category);
        p.setAuthor(author);
        p.setViews(views);
        p.setFeatured(featured);
        p.setEventDate(eventDate == null ? null : LocalDate.parse(eventDate));
        p.setTags(extraTag == null ? new ArrayList<>(List.of(scope)) : new ArrayList<>(List.of(scope, extraTag)));
        p.getPublication().setSlug(title.toLowerCase() + "-" + scope);
        p.getPublication().setStatus(published ? PublicationStatus.PUBLISHED : PublicationStatus.DRAFT);
        p.getPublication().setPublishedAt(publishedAt);
        em.persist(p);
        if (meta != null) {
            TestPostSeo seo = new TestPostSeo();
            seo.setTarget(p);
            seo.setMetaDescription(meta);
            em.persist(seo);
        }
        return p.getId();
    }

    // ---- helpers ---------------------------------------------------------------------------------------------

    private CmsTypeDescriptor post() {
        return types.get("test-post");
    }

    /** A query inside our scope: {@code extra} filters are added to the scope tag (or replace it, for a tag test). */
    private ItemQuery query(String q, StatusFilter status, String sort, Map<String, String> extra) {
        Map<String, String> filters = new LinkedHashMap<>();
        filters.put("tags", scope);
        filters.putAll(extra);
        return new ItemQuery(q, status, filters, sort, 0, 100);
    }

    private ItemQuery query(StatusFilter status, String sort, String... filterPairs) {
        Map<String, String> extra = new LinkedHashMap<>();
        for (int i = 0; i < filterPairs.length; i += 2) {
            extra.put(filterPairs[i], filterPairs[i + 1]);
        }
        return query(null, status, sort, extra);
    }

    private List<Long> ids(ItemPage page) {
        return page.items().stream().map(i -> i.entity().getId()).toList();
    }

    private List<Long> admin(ItemQuery q) {
        return ids(search.search(post(), q, Audience.ADMIN));
    }

    private void assertError(CmsTypeDescriptor t, ItemQuery q, Audience a, String key, String message) {
        assertThatThrownBy(() -> search.search(t, q, a))
                .isInstanceOfSatisfying(CmsValidationException.class,
                        e -> assertThat(e.getErrors()).containsEntry(key, message));
    }

    // ---- tests -----------------------------------------------------------------------------------------------

    @Test
    void publicSeesOnlyPublishedNotTrashed() {
        // PUBLIC ignores q and status: asking for drafts or trash changes nothing.
        ItemPage page = search.search(post(), query("echo", StatusFilter.TRASHED, null, Map.of()), Audience.PUBLIC);
        assertThat(ids(page)).containsExactly(p3, p2, p1); // default sort -publishedAt
        assertThat(page.total()).isEqualTo(3);
    }

    @Test
    void adminStatusFilters() {
        assertThat(admin(query(StatusFilter.ANY, null))).containsExactly(p5, p4, p3, p2, p1);
        assertThat(admin(query(null, null))).containsExactly(p5, p4, p3, p2, p1);
        assertThat(admin(query(StatusFilter.DRAFT, null))).containsExactly(p5, p4);
        assertThat(admin(query(StatusFilter.PUBLISHED, null))).containsExactly(p3, p2, p1);
        assertThat(admin(query(StatusFilter.TRASHED, null))).containsExactly(p6);
    }

    @Test
    void trashedOnNonSoftDeletableIs400() {
        assertError(types.get("test-plain"), new ItemQuery(null, StatusFilter.TRASHED, Map.of(), null, 0, 25),
                Audience.ADMIN, "status", "this type has no trash");
    }

    @Test
    void searchMatchesTitleAndSearchable() {
        assertThat(admin(query("ECHO", StatusFilter.ANY, null, Map.of()))).containsExactly(p5);
        assertThat(admin(query("a", StatusFilter.ANY, "title", Map.of()))).containsExactly(p1, p2, p3, p4);
        assertThat(admin(query("nothing like this", StatusFilter.ANY, null, Map.of()))).isEmpty();
        // The trash is hidden from ANY, but searchable on its own.
        assertThat(admin(query("fox", StatusFilter.ANY, null, Map.of()))).isEmpty();
        assertThat(admin(query("fox", StatusFilter.TRASHED, null, Map.of()))).containsExactly(p6);

    }

    @Test
    void searchMatchesExtensionField() {
        // metaDescription lives in the TestPostSeo table and is not searchable in the fixture, so the same type is
        // described again with that one flag switched on (descriptors are plain records).
        CmsTypeDescriptor searchable = withField(post(), "metaDescription", true);
        assertThat(ids(search.search(searchable, query("ZETA", StatusFilter.ANY, null, Map.of()), Audience.ADMIN)))
                .containsExactly(p1);
        // Without the flag the extension is not searched.
        assertThat(admin(query("ZETA", StatusFilter.ANY, null, Map.of()))).isEmpty();
    }

    @Test
    void filtersByEnumBooleanLinkTagsNumberDate() {
        assertThat(admin(query(StatusFilter.ANY, null, "category", "NEWS"))).containsExactly(p5, p3, p1);
        assertThat(admin(query(StatusFilter.ANY, null, "featured", "true"))).containsExactly(p3, p1);
        assertThat(admin(query(StatusFilter.ANY, null, "featured", "false"))).containsExactly(p2);
        assertThat(admin(query(StatusFilter.ANY, null, "author", String.valueOf(bob)))).containsExactly(p4, p2);
        assertThat(admin(query(StatusFilter.ANY, null, "views", "20"))).containsExactly(p3);
        assertThat(admin(query(StatusFilter.ANY, null, "eventDate", "2026-02-01"))).containsExactly(p2);
        assertThat(admin(query(StatusFilter.ANY, null, "title", "Echo"))).containsExactly(p5);
        // Extension field, through an exists subquery.
        assertThat(admin(query(StatusFilter.ANY, null, "metaDescription", "alpha meta"))).containsExactly(p2);
        // Tags: our scope is the filter being replaced here; "red" is only used by our p1 and p3.
        assertThat(admin(new ItemQuery(null, StatusFilter.ANY, Map.of("tags", "red", "author", String.valueOf(alice)),
                null, 0, 100)).stream().filter(List.of(p1, p3)::contains).toList()).containsExactly(p3, p1);
        // Filters work for the public too.
        assertThat(ids(search.search(post(), query(null, null, null, Map.of("category", "NEWS")), Audience.PUBLIC)))
                .containsExactly(p3, p1);
    }

    @Test
    void badFilterValuesAre400() {
        ItemQuery base = query(StatusFilter.ANY, null);
        for (Audience a : Audience.values()) {
            assertError(post(), query(StatusFilter.ANY, null, "views", "abc"), a, "views", "invalid value");
            assertError(post(), query(StatusFilter.ANY, null, "eventDate", "x"), a, "eventDate", "invalid value");
            assertError(post(), query(StatusFilter.ANY, null, "featured", "maybe"), a, "featured", "invalid value");
            assertError(post(), query(StatusFilter.ANY, null, "category", "NOPE"), a, "category", "invalid value");
            assertError(post(), query(StatusFilter.ANY, null, "author", "abc"), a, "author", "invalid value");
            assertError(post(), query(StatusFilter.ANY, null, "nope", "1"), a, "nope", "unknown filter");
            // body is rich text, internalNote has no @CmsField, gallery is not a single column.
            assertError(post(), query(StatusFilter.ANY, null, "body", "x"), a, "body", "unknown filter");
            assertError(post(), query(StatusFilter.ANY, null, "internalNote", "x"), a, "internalNote", "unknown filter");
            assertError(post(), query(StatusFilter.ANY, "body"), a, "sort", "cannot sort by 'body'");
            assertError(post(), query(StatusFilter.ANY, "-tags"), a, "sort", "cannot sort by 'tags'");
            assertError(post(), query(StatusFilter.ANY, "nope"), a, "sort", "cannot sort by 'nope'");
            assertError(post(), new ItemQuery(null, null, base.filters(), null, 0, 0), a, "limit", "must be at least 1");
            assertError(post(), new ItemQuery(null, null, base.filters(), null, -1, 10), a, "offset", "must not be negative");
        }
        // Several problems are reported together.
        assertThatThrownBy(() -> search.search(post(), query(StatusFilter.ANY, "body", "views", "abc"), Audience.ADMIN))
                .isInstanceOfSatisfying(CmsValidationException.class,
                        e -> assertThat(e.getErrors()).containsKeys("views", "sort"));
    }

    @Test
    void sortsByFieldLinkTitleExtensionAndBuiltins() {
        assertThat(admin(query(StatusFilter.ANY, "title"))).containsExactly(p1, p2, p3, p4, p5);
        assertThat(admin(query(StatusFilter.ANY, "-title"))).containsExactly(p5, p4, p3, p2, p1);
        assertThat(admin(query(StatusFilter.ANY, "-views"))).containsExactly(p2, p3, p5, p1, p4);
        // Alice's posts first (by the author's name); id descending breaks the ties.
        assertThat(admin(query(StatusFilter.ANY, "author"))).containsExactly(p5, p3, p1, p4, p2);
        assertThat(admin(query(StatusFilter.ANY, "-author"))).containsExactly(p4, p2, p5, p3, p1);
        // Extension column (published rows only, so every row has a value: no NULL ordering to depend on).
        assertThat(admin(query(StatusFilter.PUBLISHED, "metaDescription"))).containsExactly(p2, p3, p1);
        assertThat(admin(query(StatusFilter.PUBLISHED, "-publishedAt"))).containsExactly(p3, p2, p1);
        assertThat(admin(query(StatusFilter.PUBLISHED, "publishedAt"))).containsExactly(p1, p2, p3);
        assertThat(admin(query(StatusFilter.PUBLISHED, "slug"))).containsExactly(p1, p2, p3);
        assertThat(admin(query(StatusFilter.ANY, "createdAt"))).containsExactly(p1, p2, p3, p4, p5);
        // Two keys: category (DEV before NEWS, by name), then views descending.
        assertThat(admin(query(StatusFilter.ANY, "category,-views"))).containsExactly(p2, p4, p3, p5, p1);
    }

    @Test
    void defaultSortRules() {
        // Public + publishable: newest published first.
        assertThat(ids(search.search(post(), query(null, null, null, Map.of()), Audience.PUBLIC))).containsExactly(p3, p2, p1);
        // Admin: most recently updated first.
        assertThat(admin(query(StatusFilter.ANY, null))).containsExactly(p5, p4, p3, p2, p1);
        // The type's own defaultSort wins over both.
        CmsTypeDescriptor t = post();
        CmsTypeDescriptor byViews = new CmsTypeDescriptor(t.apiId(), t.entityClass(), t.publishable(), t.softDeletable(),
                t.publicApi(), t.titleField(), "views", t.nameFallback(), t.pluralFallback(), t.fields(), t.sections(),
                t.extensions());
        assertThat(ids(search.search(byViews, query(StatusFilter.ANY, null), Audience.ADMIN)))
                .containsExactly(p4, p1, p5, p3, p2);
        assertThat(ids(search.search(byViews, query(null, null, null, Map.of()), Audience.PUBLIC))).containsExactly(p1, p3, p2);
    }

    @Test
    void pagingWithOffsetNotAlignedToLimit() {
        ItemPage page = search.search(post(), new ItemQuery(null, StatusFilter.ANY, Map.of("tags", scope), "title", 3, 2),
                Audience.ADMIN);
        assertThat(ids(page)).containsExactly(p4, p5); // the 4th and 5th of Alpha..Echo
        assertThat(page.total()).isEqualTo(5);

        ItemPage beyond = search.search(post(), new ItemQuery(null, StatusFilter.ANY, Map.of("tags", scope), "title", 50, 10),
                Audience.ADMIN);
        assertThat(beyond.items()).isEmpty();
        assertThat(beyond.total()).isEqualTo(5);

        // A limit above the maximum is capped, not rejected.
        assertThat(search.search(post(), new ItemQuery(null, StatusFilter.ANY, Map.of("tags", scope), null, 0, 5000),
                Audience.ADMIN).items()).hasSize(5);
    }

    @Test
    void itemsComeWithTheirExtensionRows() {
        ItemPage page = search.search(post(), query(StatusFilter.PUBLISHED, "title"), Audience.ADMIN);
        List<String> metas = page.items().stream()
                .map(i -> i.extension(TestPostSeo.class).map(e -> ((TestPostSeo) e).getMetaDescription()).orElse(null))
                .toList();
        assertThat(metas).containsExactly("zeta meta", "alpha meta", "mid meta");
    }

    /** A copy of the type's descriptor with one field's {@code searchable} flag changed. */
    private static CmsTypeDescriptor withField(CmsTypeDescriptor t, String name, boolean searchable) {
        List<CmsFieldDescriptor> fields = t.fields().stream().map(f -> !f.name().equals(name) ? f
                : new CmsFieldDescriptor(f.name(), f.type(), f.owner(), f.javaType(), f.required(), f.maxLength(),
                        f.min(), f.max(), f.integer(), f.title(), f.listed(), searchable, f.filterable(), f.order(),
                        f.labelFallback(), f.helpFallback(), f.enumType(), f.optionsSource(), f.linkTarget(), f.field(),
                        f.records(), f.mixed())).toList();
        return new CmsTypeDescriptor(t.apiId(), t.entityClass(), t.publishable(), t.softDeletable(), t.publicApi(),
                t.titleField(), t.defaultSort(), t.nameFallback(), t.pluralFallback(), fields, t.sections(),
                t.extensions());
    }
}
