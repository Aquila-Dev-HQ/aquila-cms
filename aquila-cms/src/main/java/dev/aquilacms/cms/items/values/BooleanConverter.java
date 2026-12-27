package dev.aquilacms.cms.items.values;

import dev.aquilacms.cms.content.CmsFieldType;
import dev.aquilacms.cms.types.CmsFieldDescriptor;
import java.util.Set;

/** {@code boolean}: a JSON true/false, nothing looser (a string such as "true" is rejected). */
public class BooleanConverter implements FieldConverter {

    @Override
    public Set<CmsFieldType> types() {
        return Set.of(CmsFieldType.BOOLEAN);
    }

    @Override
    public Object read(Object entityValue, CmsFieldDescriptor f, ReadContext ctx) {
        return entityValue;
    }

    @Override
    public Object write(Object requestValue, CmsFieldDescriptor f, WriteContext ctx) {
        if (requestValue == null || requestValue instanceof Boolean) {
            return requestValue;
        }
        throw new FieldValueException("must be true or false");
    }

    @Override
    public Object toRequest(Object entityValue, CmsFieldDescriptor f) {
        return entityValue;
    }
}
