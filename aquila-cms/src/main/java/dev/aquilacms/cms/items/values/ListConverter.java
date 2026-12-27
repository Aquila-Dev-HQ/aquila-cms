package dev.aquilacms.cms.items.values;

import dev.aquilacms.cms.types.CmsFieldDescriptor;
import dev.aquilacms.cms.types.CmsTypeRegistry;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * A list of what a single-value converter handles ({@code mediaList} is a list of {@code media}, {@code links} a list
 * of {@code link}), so the per-element rules live in one place. Keeps order, drops duplicates, and on read drops the
 * elements the single converter hides (null).
 */
abstract class ListConverter implements FieldConverter {

    private final FieldConverter one;
    private final String notAListMessage;

    ListConverter(FieldConverter one, String notAListMessage) {
        this.one = one;
        this.notAListMessage = notAListMessage;
    }

    @Override
    public Object read(Object entityValue, CmsFieldDescriptor f, ReadContext ctx) {
        List<Object> out = new ArrayList<>();
        for (Object e : elements(entityValue)) {
            Object v = one.read(e, f, ctx);
            if (v != null) {
                out.add(v);
            }
        }
        return out;
    }

    @Override
    public Object write(Object requestValue, CmsFieldDescriptor f, WriteContext ctx) {
        if (requestValue == null) {
            return new ArrayList<>();
        }
        if (!(requestValue instanceof List<?> list)) {
            throw new FieldValueException(notAListMessage);
        }
        // A set keeps first-seen order and collapses the same entity named twice (em.find returns one instance per id).
        Set<Object> out = new LinkedHashSet<>();
        for (Object o : list) {
            Object v = one.write(o, f, ctx);
            if (v != null) {
                out.add(v);
            }
        }
        return new ArrayList<>(out);
    }

    @Override
    public Object toRequest(Object entityValue, CmsFieldDescriptor f) {
        return elements(entityValue).stream().map(e -> one.toRequest(e, f)).toList();
    }

    @Override
    public Set<TargetRef> references(Object entityValue, CmsFieldDescriptor f, CmsTypeRegistry types) {
        Set<TargetRef> out = new LinkedHashSet<>();
        for (Object e : elements(entityValue)) {
            out.addAll(one.references(e, f, types));
        }
        return out;
    }

    private static List<?> elements(Object entityValue) {
        return entityValue == null ? List.of() : (List<?>) entityValue;
    }
}
