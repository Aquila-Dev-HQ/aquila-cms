package dev.aquilacms.cms.types;

import dev.aquilacms.cms.content.CmsFieldType;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The extra settings a field's input needs, shared by the admin and the public type descriptions so the two never
 * drift apart. Which keys exist depends on the field type; other types get an empty map.
 */
public final class FieldOptions {

    private FieldOptions() {}

    /**
     * The settings of one field: {@code values} and {@code labels} for a select, {@code maxLength} for text,
     * {@code integer}, {@code min} and {@code max} for a number, {@code target} (an apiId) for a link, {@code records}
     * and {@code mixed} for a list of records.
     *
     * <p>{@code withMaxLength} is false for the public view, which leaves the text limit out.
     */
    public static Map<String, Object> of(CmsFieldDescriptor f, CmsTypeRegistry types, CmsLabels labels,
            CmsOptionSources sources, boolean withMaxLength) {
        Map<String, Object> o = new LinkedHashMap<>();
        CmsFieldType type = f.type();
        if (type == CmsFieldType.SELECT) {
            Map<String, String> byValue = new LinkedHashMap<>();
            if (f.optionsSource() != null) {
                byValue.putAll(sources.of(f));
            } else {
                for (Enum<?> constant : f.enumType().getEnumConstants()) {
                    byValue.put(constant.name(), labels.enumLabel(constant));
                }
            }
            o.put("values", List.copyOf(byValue.keySet()));
            o.put("labels", byValue);
        } else if (type == CmsFieldType.TEXT || type == CmsFieldType.LONG_TEXT) {
            if (withMaxLength && f.maxLength() != null) {
                o.put("maxLength", f.maxLength());
            }
        } else if (type == CmsFieldType.NUMBER) {
            o.put("integer", f.integer());
            o.put("min", f.min());
            o.put("max", f.max());
        } else if (type == CmsFieldType.LINK || type == CmsFieldType.LINKS) {
            o.put("target", types.forClass(f.linkTarget()).map(CmsTypeDescriptor::apiId).orElse(null));
        } else if (type == CmsFieldType.REPEATER) {
            // Names only: the classes themselves are described once, in the type's "records".
            o.put("records", f.records());
            o.put("mixed", f.mixed());
        }
        return o;
    }
}
