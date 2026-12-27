package dev.aquilacms.cms.types;

import dev.aquilacms.core.ExtensionInfo;
import dev.aquilacms.core.Model;
import java.util.List;
import java.util.Optional;

/**
 * The CMS's frozen view of one {@code @CmsType} entity: the Java annotations turned into plain data. Everything
 * else (forms, queries, the public API) reads this instead of reflecting on the class again.
 *
 * @param fields   own fields first, then each extension's, each group in display order
 * @param sections the same fields grouped for the form
 */
public record CmsTypeDescriptor(String apiId, Class<? extends Model> entityClass, boolean publishable,
        boolean softDeletable, boolean publicApi, String titleField, String defaultSort,
        String nameFallback, String pluralFallback,
        List<CmsFieldDescriptor> fields, List<SectionDescriptor> sections, List<ExtensionInfo> extensions) {

    public Optional<CmsFieldDescriptor> field(String name) {
        return fields.stream().filter(f -> f.name().equals(name)).findFirst();
    }

    /** Whether the public read API serves this type. */
    public boolean isPublic() {
        return publishable || publicApi;
    }
}
