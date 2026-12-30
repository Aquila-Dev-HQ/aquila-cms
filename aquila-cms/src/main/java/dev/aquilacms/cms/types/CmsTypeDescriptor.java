package dev.aquilacms.cms.types;

import dev.aquilacms.core.ExtensionInfo;
import dev.aquilacms.core.Model;
import java.util.List;
import java.util.Optional;

/**
 * The CMS's frozen view of one {@code @CmsType} entity: the Java annotations turned into plain data. Everything
 * else (forms, queries, the public API) reads this instead of reflecting on the class again.
 *
 * @param apiId         the type's name in URLs, from {@code @CmsType(apiId)}, as in {@code blog-post}
 * @param publishable   whether the entity implements {@code Publishable}
 * @param softDeletable whether the entity implements {@code SoftDeletable}
 * @param publicApi     {@code @CmsType(publicApi)}; see {@link #isPublic()} for what the public API serves
 * @param titleField    the name of the one {@code @CmsField(title = true)} field
 * @param defaultSort   {@code @CmsType(defaultSort)}; null when blank
 * @param nameFallback  {@code @CmsType(name)}, used when the messages file has no name; null when blank
 * @param pluralFallback {@code @CmsType(plural)}, used when the messages file has no plural; null when blank
 * @param fields   own fields first, then each extension's, each group in display order
 * @param sections the same fields grouped for the form
 * @param extensions the type's {@code @Extends} classes, as the entity registry gives them
 */
public record CmsTypeDescriptor(String apiId, Class<? extends Model> entityClass, boolean publishable,
        boolean softDeletable, boolean publicApi, String titleField, String defaultSort,
        String nameFallback, String pluralFallback,
        List<CmsFieldDescriptor> fields, List<SectionDescriptor> sections, List<ExtensionInfo> extensions) {

    /** The field with this name, the type's own or an extension's; empty if there is none. */
    public Optional<CmsFieldDescriptor> field(String name) {
        return fields.stream().filter(f -> f.name().equals(name)).findFirst();
    }

    /** Whether the public read API serves this type. */
    public boolean isPublic() {
        return publishable || publicApi;
    }
}
