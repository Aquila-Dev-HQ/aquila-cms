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

    // Gives the choices (value to label) of a field whose options come from a bean.
    private final CmsOptionSources sources;

    public SelectConverter(CmsOptionSources sources) {
        this.sources = sources;
    }

    @Override
    public Set<CmsFieldType> types() {
        return Set.of(CmsFieldType.SELECT);
    }

    /** The enum constant's name, or the stored string of a field whose options come from a bean. */
    @Override
    public Object read(Object entityValue, CmsFieldDescriptor f, ReadContext ctx) {
        if (entityValue == null) {
            return null;
        }
        return f.optionsSource() != null ? entityValue : ((Enum<?>) entityValue).name();
    }

    /**
     * Null or a blank string clears the field. A value that is not one of the choices is refused, with a message that
     * lists them. {@code ctx} is not used, so {@link FieldConverter#check} can pass null for it.
     */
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

    /** The refusal that names the allowed values. */
    private static FieldValueException mustBeOneOf(Collection<String> values) {
        return new FieldValueException("must be one of: " + String.join(", ", values));
    }
}
