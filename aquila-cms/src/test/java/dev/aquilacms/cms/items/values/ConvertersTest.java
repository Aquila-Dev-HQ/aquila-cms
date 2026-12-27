package dev.aquilacms.cms.items.values;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.example.testhost.content.TestAuthor;
import com.example.testhost.content.TestCategory;
import com.example.testhost.content.TestComment;
import com.example.testhost.content.TestPlain;
import com.example.testhost.content.TestPost;
import com.example.testhost.content.TestPostSeo;
import com.example.testhost.content.TestTextSection;
import dev.aquilacms.cms.controller.dto.LinkView;
import dev.aquilacms.cms.controller.dto.MediaView;
import dev.aquilacms.cms.content.CmsFieldType;
import dev.aquilacms.cms.content.PublicationStatus;
import dev.aquilacms.cms.model.MediaAsset;
import dev.aquilacms.cms.service.RichTextSanitizer;
import dev.aquilacms.cms.support.Records;
import dev.aquilacms.cms.types.CmsFieldDescriptor;
import dev.aquilacms.cms.types.CmsLabels;
import dev.aquilacms.cms.types.CmsOptionSources;
import dev.aquilacms.cms.types.CmsTypeRegistry;
import dev.aquilacms.core.EntityRegistry;
import dev.aquilacms.core.ExtensionInfo;
import dev.aquilacms.core.Model;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.context.support.StaticMessageSource;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Pure unit tests (no Spring context, no database): the registry is built from the real test entities through a
 * Mockito stand-in for {@link EntityRegistry} (Mockito is a library that makes objects which answer as a test tells
 * them to), and {@code em.find} is a mock too. Descriptors are the real ones the scanner produces.
 */
class ConvertersTest {

    private final EntityManager em = mock(EntityManager.class);
    private final CmsTypeRegistry types = registry();
    private final RichTextSanitizer sanitizer = new RichTextSanitizer();
    private final Set<Long> richMedia = new LinkedHashSet<>();
    private final WriteContext write = new WriteContext(em, types, sanitizer, richMedia);
    private final ReadContext admin = new ReadContext(ReadMode.ADMIN, "https://cdn.test", types,
            new CmsLabels(new StaticMessageSource()));
    private final ReadContext pub = new ReadContext(ReadMode.PUBLIC, "https://cdn.test", types,
            new CmsLabels(new StaticMessageSource()));

    private static CmsTypeRegistry registry() {
        EntityRegistry er = mock(EntityRegistry.class);
        when(er.entityClasses()).thenReturn(Set.of(TestPost.class, TestAuthor.class, TestPlain.class, TestPostSeo.class));
        when(er.isExtension(any())).thenAnswer(i -> i.getArgument(0) == TestPostSeo.class);
        when(er.activeClass(any())).thenAnswer(i -> i.getArgument(0));
        try {
            when(er.extensionsOf(TestPost.class)).thenReturn(List.of(new ExtensionInfo(TestPostSeo.class,
                    TestPost.class, TestPostSeo.class.getDeclaredField("target"), 0)));
        } catch (NoSuchFieldException e) {
            throw new IllegalStateException(e);
        }
        return new CmsTypeRegistry(er, mock(ConfigurableListableBeanFactory.class),
                Records.of(er, TestTextSection.class));
    }

    private CmsFieldDescriptor f(String name) {
        return types.get("test-post").field(name).orElseThrow();
    }

    private static <T extends Model> T withId(T entity, long id) {
        ReflectionTestUtils.setField(entity, "id", id);
        return entity;
    }

    private static MediaAsset asset(long id) {
        MediaAsset a = new MediaAsset();
        ReflectionTestUtils.setField(a, "id", id);
        a.setFilename("Cover Photo.png");
        a.setAltText("alt");
        a.setWidth(10);
        a.setHeight(20);
        a.setMimeType("image/png");
        return a;
    }

    private static String error(Runnable r) {
        return assertThatThrownBy(r::run).isInstanceOf(FieldValueException.class).actual().getMessage();
    }

    @Nested
    class Text {
        private final TextConverter c = new TextConverter();

        @Test
        void keepsTextAndTreatsBlankAsMissing() {
            assertThat(c.write("Hi", f("title"), write)).isEqualTo("Hi");
            assertThat(c.write("   ", f("title"), write)).isNull();
            assertThat(c.write(null, f("title"), write)).isNull();
        }

        @Test
        void rejectsOverLongText() {
            // test-post "title" has @Size(max = 200)
            assertThat(c.write("a".repeat(200), f("title"), write)).isNotNull();
            assertThat(error(() -> c.write("a".repeat(201), f("title"), write)))
                    .isEqualTo("must be at most 200 characters");
        }

        @Test
        void rejectsNonText() {
            assertThat(error(() -> c.write(5, f("title"), write))).isEqualTo("must be text");
        }
    }

    @Nested
    class RichText {
        private final RichTextConverter c = new RichTextConverter(sanitizer);

        @Test
        void sanitisesAndCollectsMedia() {
            when(em.find(MediaAsset.class, 7L)).thenReturn(asset(7));

            Object html = c.write("<p>Hi<script>x</script></p><img data-cms-media=\"7\">", f("body"), write);

            assertThat((String) html).contains("<p>Hi</p>").contains("data-cms-media=\"7\"").doesNotContain("script");
            assertThat(richMedia).containsExactly(7L);
        }

        @Test
        void emptyLookingHtmlIsNull() {
            assertThat(c.write("<p></p>", f("body"), write)).isNull();
            assertThat(c.write("<script>x</script>", f("body"), write)).isNull();
        }

        @Test
        void overLongSanitisedHtmlRejected() {
            // test-post "body" is a 20000-character column
            assertThat(error(() -> c.write("<p>" + "a".repeat(20000) + "</p>", f("body"), write)))
                    .isEqualTo("must be at most 20000 characters");
        }

        @Test
        void publicReadAbsolutisesAdminReadDoesNot() {
            String stored = "<p><img src=\"/cms/media/7/a.png\" data-cms-media=\"7\"></p>";

            assertThat((String) c.read(stored, f("body"), pub)).contains("https://cdn.test/cms/media/7/a.png");
            assertThat(c.read(stored, f("body"), admin)).isEqualTo(stored);
        }
    }

    @Nested
    class Number {
        private final NumberConverter c = new NumberConverter();

        @Test
        void wholeNumbersFromNumbersAndStrings() {
            assertThat(c.write("12", f("views"), write)).isEqualTo(12);
            assertThat(c.write(12, f("views"), write)).isEqualTo(12);
            assertThat(c.write(12.0, f("views"), write)).isEqualTo(12);
        }

        @Test
        void rejectsFractionGarbageAndOverflow() {
            assertThat(error(() -> c.write(1.5, f("views"), write))).isEqualTo("must be a whole number");
            assertThat(error(() -> c.write("abc", f("views"), write))).isEqualTo("must be a number");
            assertThat(error(() -> c.write(true, f("views"), write))).isEqualTo("must be a number");
            assertThat(error(() -> c.write(Double.NaN, f("views"), write))).isEqualTo("must be a number");
            assertThat(error(() -> c.write(Integer.MAX_VALUE + 1L, f("views"), write))).isEqualTo("is too large");
        }

        @Test
        void decimalKeepsItsScale() {
            assertThat(c.write(new BigDecimal("1.50"), f("rating"), write)).isEqualTo(new BigDecimal("1.50"));
            assertThat(c.write("2.250", f("rating"), write)).isEqualTo(new BigDecimal("2.250"));
        }

        @Test
        void blankIsNullAndReadReturnsTheValue() {
            assertThat(c.write("", f("views"), write)).isNull();
            assertThat(c.read(5, f("views"), admin)).isEqualTo(5);
            assertThat(c.toRequest(new BigDecimal("1.5"), f("rating"))).isEqualTo(new BigDecimal("1.5"));
        }
    }

    @Nested
    class Bool {
        private final BooleanConverter c = new BooleanConverter();

        @Test
        void onlyBooleans() {
            assertThat(c.write(true, f("featured"), write)).isEqualTo(true);
            assertThat(error(() -> c.write("true", f("featured"), write))).isEqualTo("must be true or false");
        }
    }

    @Nested
    class DateOnly {
        private final DateConverter c = new DateConverter();

        @Test
        void roundTrip() {
            assertThat(c.write("2026-01-02", f("eventDate"), write)).isEqualTo(LocalDate.of(2026, 1, 2));
            assertThat(c.read(LocalDate.of(2026, 1, 2), f("eventDate"), admin)).isEqualTo("2026-01-02");
        }

        @Test
        void impossibleDateRejected() {
            assertThat(error(() -> c.write("2026-02-30", f("eventDate"), write)))
                    .isEqualTo("must be a date (yyyy-MM-dd)");
            assertThat(error(() -> c.write(5, f("eventDate"), write))).isEqualTo("must be a date (yyyy-MM-dd)");
        }
    }

    @Nested
    class DateTime {
        private final DateTimeConverter c = new DateTimeConverter();

        @Test
        void offsetConvertedToUtcInstant() {
            assertThat(c.write("2026-01-02T10:00:00+02:00", f("happensAt"), write))
                    .isEqualTo(Instant.parse("2026-01-02T08:00:00Z"));
            assertThat(c.read(Instant.parse("2026-01-02T08:00:00Z"), f("happensAt"), admin))
                    .isEqualTo("2026-01-02T08:00:00Z");
        }

        @Test
        void truncatesToMicroseconds() {
            assertThat(c.write("2026-01-02T08:00:00.123456789Z", f("happensAt"), write))
                    .isEqualTo(Instant.parse("2026-01-02T08:00:00.123456Z"));
        }

        @Test
        void withoutOffsetRejected() {
            assertThat(error(() -> c.write("2026-01-02T10:00:00", f("happensAt"), write)))
                    .isEqualTo("must be an ISO-8601 date-time with offset");
        }
    }

    @Nested
    class Select {
        private final SelectConverter c = new SelectConverter(mock(CmsOptionSources.class));

        @Test
        void constantByExactName() {
            assertThat(c.write("NEWS", f("category"), write)).isEqualTo(TestCategory.NEWS);
            assertThat(c.read(TestCategory.NEWS, f("category"), admin)).isEqualTo("NEWS");
            assertThat(c.write("", f("category"), write)).isNull();
        }

        @Test
        void otherSpellingsRejected() {
            assertThat(error(() -> c.write("news", f("category"), write))).isEqualTo("must be one of: NEWS, DEV");
            assertThat(error(() -> c.write("X", f("category"), write))).isEqualTo("must be one of: NEWS, DEV");
        }
    }

    @Nested
    class Tags {
        private final TagsConverter c = new TagsConverter();

        @Test
        void trimsDropsEmptiesAndDeduplicates() {
            assertThat(c.write(List.of(" a ", "", "b", "a"), f("tags"), write)).isEqualTo(List.of("a", "b"));
            assertThat(c.write(List.of(" ", ""), f("tags"), write)).isEqualTo(List.of());
        }

        @Test
        void rejectsNonLists() {
            assertThat(error(() -> c.write("a,b", f("tags"), write))).isEqualTo("must be a list of text");
            assertThat(error(() -> c.write(List.of(1), f("tags"), write))).isEqualTo("must be a list of text");
        }

        @Test
        void readGivesAListOfStrings() {
            assertThat(c.read(new ArrayList<>(List.of("a")), f("tags"), admin)).isEqualTo(List.of("a"));
            assertThat(c.read(null, f("tags"), admin)).isEqualTo(List.of());
        }
    }

    @Nested
    class Media {
        private final MediaConverter c = new MediaConverter();

        @Test
        void writeFindsTheAsset() {
            MediaAsset a = asset(7);
            when(em.find(MediaAsset.class, 7L)).thenReturn(a);

            assertThat(c.write(7, f("cover"), write)).isSameAs(a);
            assertThat(error(() -> c.write(8, f("cover"), write))).isEqualTo("media #8 not found");
            assertThat(error(() -> c.write("x", f("cover"), write))).isEqualTo("must be a media id");
            assertThat(c.write(null, f("cover"), write)).isNull();
        }

        @Test
        void readToRequestAndReferences() {
            MediaAsset a = asset(7);

            assertThat(c.read(a, f("cover"), admin)).isEqualTo(
                    new MediaView(7, "https://cdn.test/cms/media/7/Cover-Photo.png", "alt", 10, 20, "image/png"));
            assertThat(c.toRequest(a, f("cover"))).isEqualTo(7L);
            assertThat(c.references(a, f("cover"), types)).containsExactly(new TargetRef("cms-media", 7));
            assertThat(c.references(null, f("cover"), types)).isEmpty();
        }
    }

    @Nested
    class MediaList {
        private final MediaListConverter c = new MediaListConverter();

        @Test
        void orderedDeduplicatedAndNamesTheMissingId() {
            MediaAsset a = asset(7);
            MediaAsset b = asset(8);
            when(em.find(MediaAsset.class, 7L)).thenReturn(a);
            when(em.find(MediaAsset.class, 8L)).thenReturn(b);

            assertThat(c.write(List.of(8, 7, 8), f("gallery"), write)).isEqualTo(List.of(b, a));
            assertThat(error(() -> c.write(List.of(7, 99), f("gallery"), write))).isEqualTo("media #99 not found");
            assertThat(error(() -> c.write(7, f("gallery"), write))).isEqualTo("must be a list of media ids");
            assertThat(c.toRequest(List.of(b, a), f("gallery"))).isEqualTo(List.of(8L, 7L));
            assertThat(c.references(List.of(b, a), f("gallery"), types))
                    .containsExactly(new TargetRef("cms-media", 8), new TargetRef("cms-media", 7));
            assertThat(((List<?>) c.read(List.of(a), f("gallery"), admin))).hasSize(1);
        }
    }

    @Nested
    class Link {
        private final LinkConverter c = new LinkConverter();

        private TestAuthor author(long id, String name) {
            TestAuthor a = withId(new TestAuthor(), id);
            a.setName(name);
            return a;
        }

        @Test
        void writeFindsActiveTargetOnly() {
            TestAuthor ok = author(3, "Ann");
            TestAuthor trashed = author(4, "Gone");
            trashed.getSoftDeletion().setDeletedAt(Instant.now());
            when(em.find(TestAuthor.class, 3L)).thenReturn(ok);
            when(em.find(TestAuthor.class, 4L)).thenReturn(trashed);

            assertThat(c.write(3, f("author"), write)).isSameAs(ok);
            assertThat(error(() -> c.write(5, f("author"), write))).isEqualTo("test-author #5 not found");
            assertThat(error(() -> c.write(4, f("author"), write))).isEqualTo("test-author #4 not found");
        }

        @Test
        void adminReadShowsTitleAndNoSlugForNonPublishable() {
            assertThat(c.read(author(3, "Ann"), f("author"), admin)).isEqualTo(new LinkView(3, "Ann", null));
            assertThat(c.toRequest(author(3, "Ann"), f("author"))).isEqualTo(3L);
            assertThat(c.references(author(3, "Ann"), f("author"), types))
                    .containsExactly(new TargetRef("test-author", 3));
        }

        @Test
        void publicReadHidesTrashed() {
            TestAuthor trashed = author(4, "Gone");
            trashed.getSoftDeletion().setDeletedAt(Instant.now());

            assertThat(c.read(trashed, f("author"), pub)).isNull();
            assertThat(c.read(trashed, f("author"), admin)).isEqualTo(new LinkView(4, "Gone", null));
            assertThat(c.read(author(3, "Ann"), f("author"), pub)).isEqualTo(new LinkView(3, "Ann", null));
        }

        @Test
        void publicReadHidesTargetsOfPrivateOrUnmanagedTypes() {
            // test-plain is managed but not public; TestComment is an entity the CMS doesn't manage at all. The
            // converter reads whatever entity it is handed, so f("author") stands in for any link field.
            TestPlain plain = withId(new TestPlain(), 5);
            plain.setLabel("Private");
            TestComment comment = withId(new TestComment(), 6);

            assertThat(c.read(plain, f("author"), pub)).isNull();
            assertThat(c.read(comment, f("author"), pub)).isNull();
            assertThat(c.read(plain, f("author"), admin)).isEqualTo(new LinkView(5, "Private", null));
        }

        @Test
        void slugOnlyForPublishableTargets() {
            // TestPost is publishable; borrow the converter's read directly with a post as the "target".
            TestPost post = withId(new TestPost(), 9);
            post.setTitle("Hello");
            post.getPublication().setSlug("hello");

            assertThat(c.read(post, f("author"), admin)).isEqualTo(new LinkView(9, "Hello", "hello"));
            // A draft post is hidden from the public, a published one is shown.
            assertThat(c.read(post, f("author"), pub)).isNull();
            post.getPublication().setStatus(PublicationStatus.PUBLISHED);
            assertThat(c.read(post, f("author"), pub)).isEqualTo(new LinkView(9, "Hello", "hello"));
        }
    }

    @Nested
    class Links {
        private final LinksConverter c = new LinksConverter();

        @Test
        void sameRulesOverAList() {
            TestAuthor a = withId(new TestAuthor(), 3);
            a.setName("Ann");
            TestAuthor hidden = withId(new TestAuthor(), 4);
            hidden.setName("Gone");
            hidden.getSoftDeletion().setDeletedAt(Instant.now());
            when(em.find(TestAuthor.class, 3L)).thenReturn(a);

            assertThat(c.write(List.of(3), f("related"), write)).isEqualTo(List.of(a));
            assertThat(error(() -> c.write(List.of(3, 6), f("related"), write))).isEqualTo("test-author #6 not found");
            assertThat(c.read(List.of(a, hidden), f("related"), pub)).isEqualTo(List.of(new LinkView(3, "Ann", null)));
            assertThat((List<?>) c.read(List.of(a, hidden), f("related"), admin)).hasSize(2);
            TestPlain plain = withId(new TestPlain(), 5);
            assertThat(c.read(List.of(plain, a), f("related"), pub)).isEqualTo(List.of(new LinkView(3, "Ann", null)));
            assertThat(c.toRequest(List.of(a), f("related"))).isEqualTo(List.of(3L));
            assertThat(c.references(List.of(a), f("related"), types)).containsExactly(new TargetRef("test-author", 3));
        }
    }

    @Test
    void everyFieldTypeIsClaimedExactlyOnce() {
        List<FieldConverter> all = List.of(new TextConverter(), new RichTextConverter(sanitizer), new NumberConverter(),
                new BooleanConverter(), new DateConverter(), new DateTimeConverter(), new SelectConverter(mock(CmsOptionSources.class)),
                new TagsConverter(), new MediaConverter(), new MediaListConverter(), new LinkConverter(),
                new LinksConverter(), new RepeaterConverter(null, null, null, null));
        FieldConverters converters = new FieldConverters(all);

        for (CmsFieldType t : CmsFieldType.values()) {
            if (t != CmsFieldType.INFER) {
                assertThat(converters.get(t).types()).contains(t);
            }
        }
    }
}
