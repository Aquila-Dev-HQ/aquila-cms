package dev.aquilacms.cms.items.values;

import dev.aquilacms.cms.content.CmsFieldType;
import dev.aquilacms.cms.types.CmsFieldDescriptor;
import java.util.Set;

/**
 * {@code text} and {@code longText}: a plain string. Blank counts as "not given" and becomes {@code null} (as the old
 * handlers did), so an optional field never stores {@code ""} and a required one fails Bean Validation. A value over
 * the field's maximum length is rejected (see {@link #checkLength}).
 */
public class TextConverter implements FieldConverter {

    @Override
    public Set<CmsFieldType> types() {
        return Set.of(CmsFieldType.TEXT, CmsFieldType.LONG_TEXT);
    }

    @Override
    public Object read(Object entityValue, CmsFieldDescriptor f, ReadContext ctx) {
        return entityValue;
    }

    /** The string as it was sent (not trimmed), or null when it is blank. The length is checked before that. */
    @Override
    public Object write(Object requestValue, CmsFieldDescriptor f, WriteContext ctx) {
        if (requestValue == null) {
            return null;
        }
        if (!(requestValue instanceof String s)) {
            throw new FieldValueException("must be text");
        }
        checkLength(s, f);
        return s.isBlank() ? null : s;
    }

    /**
     * Rejects a string longer than the field's {@code maxLength} (its {@code @Size(max)}, else the column length), so
     * the editor sees a field error instead of the database failing the INSERT. Shared with the rich-text converter.
     */
    static void checkLength(String s, CmsFieldDescriptor f) {
        if (f.maxLength() != null && s.length() > f.maxLength()) {
            throw new FieldValueException("must be at most " + f.maxLength() + " characters");
        }
    }

    @Override
    public Object toRequest(Object entityValue, CmsFieldDescriptor f) {
        return entityValue;
    }
}
