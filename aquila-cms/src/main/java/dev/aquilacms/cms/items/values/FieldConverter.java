package dev.aquilacms.cms.items.values;

import dev.aquilacms.cms.content.CmsFieldType;
import dev.aquilacms.cms.items.BindMode;
import dev.aquilacms.cms.types.CmsFieldDescriptor;
import dev.aquilacms.cms.types.CmsTypeRegistry;
import java.util.Set;

/**
 * Converts one kind of field between the entity's Java value and JSON. There is one per {@link CmsFieldType}; they are
 * beans, so a site can replace a built-in by declaring its own for the same type (see {@link FieldConverters}).
 *
 * <p>Three shapes of the same value exist: the <em>entity</em> value (a {@code LocalDate}, a {@code MediaAsset}), the
 * <em>read</em> shape the API shows (a string, a {@code MediaView}), and the <em>request</em> shape the form sends back
 * (a string, a media id). {@code toRequest} is the request shape of an existing entity value, so a stored edit and a
 * live row can be compared.
 */
public interface FieldConverter {

    /** The field types this converter handles; usually one. */
    Set<CmsFieldType> types();

    /** Entity value to what is serialised to JSON. */
    Object read(Object entityValue, CmsFieldDescriptor f, ReadContext ctx);

    /** Request value to entity value. Throws {@link FieldValueException} (its message goes beside the field). */
    Object write(Object requestValue, CmsFieldDescriptor f, WriteContext ctx);

    /** Entity value to the shape a form would send for it (ids for media and links). */
    Object toRequest(Object entityValue, CmsFieldDescriptor f);

    /**
     * The value as a pending edit stores it: the request shape, plus what would be lost by the time the edit is
     * published. For a list of records that is each record's {@code _refs}, the note of what it refers to: if its class
     * goes while it is only in the edit, nothing else says which images and items it uses. {@link #write} must accept
     * this shape, because publishing replays the stored edit through it. Two values are never compared in this shape,
     * only in the one of {@link #toRequest}.
     */
    default Object toDraft(Object entityValue, CmsFieldDescriptor f) {
        return toRequest(entityValue, f);
    }

    /**
     * Checks a value the item already holds, before the item is published or taken offline. Throws
     * {@link FieldValueException} for what Bean Validation on the entity can't see: here, a value that has stopped being
     * one of its field's options.
     *
     * @param mode STRICT, or STRICT_EXCEPT_OPTIONS to let such a value through
     */
    default void check(Object entityValue, CmsFieldDescriptor f, BindMode mode) {
        if (mode == BindMode.STRICT && f.optionsSource() != null && entityValue != null) {
            write(entityValue, f, null);
        }
    }

    /** The items and media this value points at, for "used by" tracking. */
    default Set<TargetRef> references(Object entityValue, CmsFieldDescriptor f, CmsTypeRegistry types) {
        return Set.of();
    }
}
