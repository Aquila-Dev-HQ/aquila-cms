package dev.aquilacms.cms.records;

import dev.aquilacms.cms.content.RecordModel;
import dev.aquilacms.cms.types.CmsFieldDescriptor;
import java.util.List;

/**
 * What the CMS knows about one record class, read once at startup. It is to a record class what
 * {@code CmsTypeDescriptor} is to an entity, and describes the fields in the same way.
 *
 * @param name          the record type name, stored as {@code _type}
 * @param labelFallback the label when the messages file has none: the class name without its base's suffix, in words
 * @param fields        in display order, inherited ones included
 */
public record RecordDescriptor(String name, Class<? extends RecordModel> recordClass, String labelFallback,
        List<CmsFieldDescriptor> fields) {

    /** The field with this name; an {@code IllegalArgumentException} if the record class has none. */
    public CmsFieldDescriptor field(String name) {
        return fields.stream().filter(f -> f.name().equals(name)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException(recordClass.getName() + " has no field '" + name + "'"));
    }
}
