package dev.aquilacms.cms.types;

import dev.aquilacms.cms.records.RecordDescriptor;
import java.util.Locale;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;

/**
 * Resolves every label the admin and the API show, from the site's own messages file (messages.properties on the
 * host's classpath). {@link MessageSource} is Spring's interface for looking up a text by its key and a locale, with
 * one messages file per language. The CMS ships no messages file (the site owns its wording), so every lookup has
 * fallbacks and a missing key never throws.
 *
 * <p>Lookup order, first hit wins: the messages key, then the annotation value ({@code @CmsType(name)},
 * {@code @CmsField(label)}), then a readable form of the Java identifier.
 *
 * <p>Keys use the simple class name: {@code TestPost}, {@code TestPost.plural}, {@code TestPost.description},
 * {@code TestPost.title}, {@code TestPost.title.help}, {@code TestCategory.NEWS}. An extension field is keyed by the
 * extension class that declares it ({@code TestPostSeo.metaDescription}), not by the entity it extends; a field inside
 * a record by its record class.
 *
 * <p>The locale is the current request's ({@link LocaleContextHolder} is Spring's thread-local, in which each request's
 * thread finds its own locale), so one bean serves every request.
 */
public class CmsLabels {

    private final MessageSource messages;

    public CmsLabels(MessageSource messages) {
        this.messages = messages;
    }

    /** The type's name in the singular, as in "Blog post". */
    public String typeName(CmsTypeDescriptor t) {
        String simple = t.entityClass().getSimpleName();
        return lookup(simple, t.nameFallback(), readable(simple));
    }

    /** The type's name in the plural; without a key or an annotation value, the singular with an "s". */
    public String typePlural(CmsTypeDescriptor t) {
        return lookup(t.entityClass().getSimpleName() + ".plural", t.pluralFallback(), typeName(t) + "s");
    }

    /** Null when the site gave no description. */
    public String typeDescription(CmsTypeDescriptor t) {
        return lookup(t.entityClass().getSimpleName() + ".description", null, null);
    }

    /** A field's label, keyed by the class the descriptor names as its owner (see the class comment). */
    public String fieldLabel(CmsFieldDescriptor f) {
        return lookup(f.owner().getSimpleName() + "." + f.name(), f.labelFallback(), readable(f.name()));
    }

    /** Null when there is no help text. */
    public String fieldHelp(CmsFieldDescriptor f) {
        return lookup(f.owner().getSimpleName() + "." + f.name() + ".help", f.helpFallback(), null);
    }

    /** The label of an enum constant, as a select shows it. */
    public String enumLabel(Enum<?> e) {
        // getDeclaringClass, not getClass: a constant with a body is an anonymous subclass with no simple name.
        return lookup(e.getDeclaringClass().getSimpleName() + "." + e.name(), null, readable(e.name()));
    }

    /** The heading of an extension's group of fields in the edit form. */
    public String sectionLabel(Class<?> extensionClass) {
        String simple = extensionClass.getSimpleName();
        return lookup(simple, null, readable(simple));
    }

    /** A record class's own label. Its fields go through {@link #fieldLabel}, as {@code TextSection.heading}. */
    public String recordLabel(RecordDescriptor r) {
        return lookup(r.recordClass().getSimpleName(), null, r.labelFallback());
    }

    /** Labels for the fields the capabilities add: Publication.slug / status / publishedAt, SoftDeletion.deletedAt. */
    public String capabilityLabel(String key) {
        String fallback = switch (key) {
            case "Publication.slug" -> "Slug";
            case "Publication.status" -> "Status";
            case "Publication.publishedAt" -> "Published at";
            case "SoftDeletion.deletedAt" -> "Trashed at";
            default -> readable(key.substring(key.lastIndexOf('.') + 1));
        };
        return lookup(key, null, fallback);
    }

    /** "publishedAt" → "Published at", "BlogPost" → "Blog post", "IN_REVIEW" → "In review", "NEWS" → "News". */
    public static String readable(String identifier) {
        // Break before an upper-case letter that follows a lower-case letter or digit (camelCase), and turn
        // underscores into spaces. A run of capitals such as NEWS has no such boundary, so it stays one word.
        String words = identifier.replace('_', ' ').replaceAll("(?<=[a-z0-9])(?=[A-Z])", " ").trim().toLowerCase(Locale.ROOT);
        return words.isEmpty() ? words : Character.toUpperCase(words.charAt(0)) + words.substring(1);
    }

    /**
     * The first of: the messages file's text for the key, the annotation value, {@code last}. A blank text counts as
     * none. Null only when {@code last} is.
     */
    private String lookup(String key, String annotationValue, String last) {
        // Passing a null default makes getMessage return null for a missing key instead of throwing
        // NoSuchMessageException (the overload without a default would throw).
        String fromFile = messages.getMessage(key, null, null, LocaleContextHolder.getLocale());
        if (fromFile != null && !fromFile.isBlank()) {
            return fromFile;
        }
        if (annotationValue != null && !annotationValue.isBlank()) {
            return annotationValue;
        }
        return last;
    }
}
