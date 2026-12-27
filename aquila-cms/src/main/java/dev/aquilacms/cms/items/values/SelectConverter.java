package dev.aquilacms.cms.items.values;

import dev.aquilacms.cms.content.CmsFieldType;
import dev.aquilacms.cms.types.CmsFieldDescriptor;
import dev.aquilacms.cms.types.CmsOptionSources;
import java.util.Arrays;
import java.util.Collection;
import java.util.Map;
import java.util.Set;

/**
 * {@code select}, case-sensitive, in one of two kinds: a Java enum, sent and shown as the constant's name
 * ({@code "NEWS"}), or a {@code String} whose choices come from a bean ({@code @CmsField(options = ...)}), sent and
 * stored as it is.
 */
public class SelectConverter implements FieldConverter {

    private final CmsOptionSources sources;

    public SelectConverter(CmsOptionSources sources) {
        this.sources = sources;
    }

    @Override
    public Set<CmsFieldType> types() {
        return Set.of(CmsFieldType.SELECT);
    }

    @Override
    public Object read(Object entityValue, CmsFieldDescriptor f, ReadContext ctx) {
        if (entityValue == null) {
            return null;
        }
        return f.optionsSource() != null ? entityValue : ((Enum<?>) entityValue).name();
    }

    @Override
    public Object write(Object requestValue, CmsFieldDescriptor f, WriteContext ctx) {
        if (requestValue == null || requestValue instanceof String s && s.isBlank()) {
            return null;
        }
        if (f.optionsSource() != null) {
            Map<String, String> options = sources.of(f);
            if (requestValue instanceof String s && options.containsKey(s)) {
                return s;
            }
            throw mustBeOneOf(options.keySet());
        }
        Enum<?>[] constants = f.enumType().getEnumConstants();
        for (Enum<?> e : constants) {
            if (e.name().equals(requestValue)) {
                return e;
            }
        }
        throw mustBeOneOf(Arrays.stream(constants).map(Enum::name).toList());
    }

    @Override
    public Object toRequest(Object entityValue, CmsFieldDescriptor f) {
        return read(entityValue, f, null);
    }

    private static FieldValueException mustBeOneOf(Collection<String> values) {
        return new FieldValueException("must be one of: " + String.join(", ", values));
    }
}
