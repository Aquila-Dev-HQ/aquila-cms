package dev.aquilacms.cms.items.values;

import dev.aquilacms.cms.content.CmsFieldType;
import dev.aquilacms.cms.types.CmsFieldDescriptor;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** {@code tags}: a list of strings. Each is trimmed, empties are dropped and duplicates collapse, keeping order. */
public class TagsConverter implements FieldConverter {

    @Override
    public Set<CmsFieldType> types() {
        return Set.of(CmsFieldType.TAGS);
    }

    /** A copy of the list; an empty list for null. */
    @Override
    public Object read(Object entityValue, CmsFieldDescriptor f, ReadContext ctx) {
        return entityValue == null ? List.of() : new ArrayList<>((List<?>) entityValue);
    }

    /** Null becomes an empty list. Anything but a list of strings is refused. */
    @Override
    public Object write(Object requestValue, CmsFieldDescriptor f, WriteContext ctx) {
        if (requestValue == null) {
            return new ArrayList<String>();
        }
        if (!(requestValue instanceof List<?> list)) {
            throw new FieldValueException("must be a list of text");
        }
        Set<String> out = new LinkedHashSet<>();
        for (Object o : list) {
            if (!(o instanceof String s)) {
                throw new FieldValueException("must be a list of text");
            }
            String t = s.trim();
            if (!t.isEmpty()) {
                out.add(t);
            }
        }
        return new ArrayList<>(out);
    }

    @Override
    public Object toRequest(Object entityValue, CmsFieldDescriptor f) {
        return read(entityValue, f, null);
    }
}
