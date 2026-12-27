package dev.aquilacms.cms.types;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.testhost.content.TestCategory;
import com.example.testhost.content.TestPost;
import com.example.testhost.content.TestPostSeo;
import com.example.testhost.content.TestTextSection;
import dev.aquilacms.cms.content.CmsFieldType;
import dev.aquilacms.cms.records.RecordDescriptor;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.StaticMessageSource;

/**
 * Pure unit tests: a {@link StaticMessageSource} is an in-memory messages file that the test fills itself,
 * so no Spring context is needed. Messages are registered for the locale LocaleContextHolder reports,
 * which is the one CmsLabels asks for.
 */
class CmsLabelsTest {

    private final StaticMessageSource messages = new StaticMessageSource();
    private final CmsLabels labels = new CmsLabels(messages);

    private static final Locale LOCALE = org.springframework.context.i18n.LocaleContextHolder.getLocale();

    private void msg(String key, String value) {
        messages.addMessage(key, LOCALE, value);
    }

    private static CmsTypeDescriptor type(String nameFallback, String pluralFallback) {
        return new CmsTypeDescriptor("test-post", TestPost.class, false, false, false, "title", null, nameFallback,
                pluralFallback, List.of(), List.of(), List.of());
    }

    private static CmsFieldDescriptor field(String name, Class<?> owner, String label,
            String help) {
        return new CmsFieldDescriptor(name, CmsFieldType.TEXT, owner, String.class, false, null, null, null, false,
                false, false, false, false, 0, label, help, null, null, null, null, List.of(), false);
    }

    @Test
    void typeNameOrder() {
        assertThat(labels.typeName(type(null, null))).isEqualTo("Test post");
        assertThat(labels.typeName(type("Article", null))).isEqualTo("Article");
        msg("TestPost", "Blog entry");
        assertThat(labels.typeName(type("Article", null))).isEqualTo("Blog entry");
    }

    @Test
    void typePluralOrder() {
        assertThat(labels.typePlural(type(null, null))).isEqualTo("Test posts");
        assertThat(labels.typePlural(type(null, "Articles"))).isEqualTo("Articles");
        msg("TestPost.plural", "Blog entries");
        assertThat(labels.typePlural(type(null, "Articles"))).isEqualTo("Blog entries");
    }

    @Test
    void typePluralDerivesFromResolvedName() {
        msg("TestPost", "Blog entry");
        assertThat(labels.typePlural(type(null, null))).isEqualTo("Blog entrys");
    }

    @Test
    void missingDescriptionIsNull() {
        assertThat(labels.typeDescription(type(null, null))).isNull();
        msg("TestPost.description", "Posts on the site");
        assertThat(labels.typeDescription(type(null, null))).isEqualTo("Posts on the site");
    }

    @Test
    void fieldLabelOrder() {
        assertThat(labels.fieldLabel(field("publishedBy", TestPost.class, null, null))).isEqualTo("Published by");
        assertThat(labels.fieldLabel(field("publishedBy", TestPost.class, "Author", null))).isEqualTo("Author");
        msg("TestPost.publishedBy", "Written by");
        assertThat(labels.fieldLabel(field("publishedBy", TestPost.class, "Author", null))).isEqualTo("Written by");
    }

    @Test
    void fieldHelpOrder() {
        assertThat(labels.fieldHelp(field("title", TestPost.class, null, null))).isNull();
        assertThat(labels.fieldHelp(field("title", TestPost.class, null, "Shown in lists"))).isEqualTo("Shown in lists");
        msg("TestPost.title.help", "The headline");
        assertThat(labels.fieldHelp(field("title", TestPost.class, null, "Shown in lists"))).isEqualTo("The headline");
    }

    @Test
    void extensionFieldIsKeyedByTheExtensionClass() {
        CmsFieldDescriptor f = field("metaDescription", TestPostSeo.class, null, null);
        assertThat(labels.fieldLabel(f)).isEqualTo("Meta description");
        msg("TestPost.metaDescription", "wrong owner");
        assertThat(labels.fieldLabel(f)).isEqualTo("Meta description");
        msg("TestPostSeo.metaDescription", "Search summary");
        assertThat(labels.fieldLabel(f)).isEqualTo("Search summary");
    }

    @Test
    void recordLabelOrder() {
        RecordDescriptor r = new RecordDescriptor("text", TestTextSection.class, "Text", List.of());
        CmsFieldDescriptor f = field("heading", TestTextSection.class, "Title", null);
        assertThat(labels.recordLabel(r)).isEqualTo("Text");
        assertThat(labels.fieldLabel(f)).isEqualTo("Title");
        msg("TestTextSection", "Words");
        msg("TestTextSection.heading", "Headline");
        msg("TestTextSection.heading.help", "Above the text");
        assertThat(labels.recordLabel(r)).isEqualTo("Words");
        assertThat(labels.fieldLabel(f)).isEqualTo("Headline");
        assertThat(labels.fieldHelp(f)).isEqualTo("Above the text");
    }

    @Test
    void sectionLabelOrder() {
        assertThat(labels.sectionLabel(TestPostSeo.class)).isEqualTo("Test post seo");
        msg("TestPostSeo", "SEO");
        assertThat(labels.sectionLabel(TestPostSeo.class)).isEqualTo("SEO");
    }

    @Test
    void enumLabelOrder() {
        assertThat(labels.enumLabel(TestCategory.NEWS)).isEqualTo("News");
        msg("TestCategory.NEWS", "Latest news");
        assertThat(labels.enumLabel(TestCategory.NEWS)).isEqualTo("Latest news");
        assertThat(labels.enumLabel(TestCategory.DEV)).isEqualTo("Dev");
    }

    @Test
    void capabilityLabels() {
        assertThat(labels.capabilityLabel("Publication.slug")).isEqualTo("Slug");
        assertThat(labels.capabilityLabel("Publication.status")).isEqualTo("Status");
        assertThat(labels.capabilityLabel("Publication.publishedAt")).isEqualTo("Published at");
        assertThat(labels.capabilityLabel("SoftDeletion.deletedAt")).isEqualTo("Trashed at");
        msg("Publication.slug", "URL name");
        assertThat(labels.capabilityLabel("Publication.slug")).isEqualTo("URL name");
    }

    @Test
    void readableTurnsIdentifiersIntoWords() {
        assertThat(CmsLabels.readable("publishedAt")).isEqualTo("Published at");
        assertThat(CmsLabels.readable("NEWS")).isEqualTo("News");
        assertThat(CmsLabels.readable("BlogPost")).isEqualTo("Blog post");
        assertThat(CmsLabels.readable("IN_REVIEW")).isEqualTo("In review");
        assertThat(CmsLabels.readable("metaDescription")).isEqualTo("Meta description");
    }
}
