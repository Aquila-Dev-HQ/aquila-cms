package dev.aquilacms.cms.types;

import dev.aquilacms.core.Model;
import java.util.List;

/**
 * A group of fields shown together in the admin form: the type's own fields, then one section per extension that
 * declares fields (see {@code @Extends}).
 *
 * @param extensionClass the extension entity, or null for the type's own section
 * @param fieldNames     the fields in display order
 */
public record SectionDescriptor(Class<? extends Model> extensionClass, List<String> fieldNames) {
}
