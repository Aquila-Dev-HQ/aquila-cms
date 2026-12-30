package dev.aquilacms.cms.items;

import dev.aquilacms.cms.config.AquilaCmsProperties;
import dev.aquilacms.cms.content.CmsFieldType;
import dev.aquilacms.cms.items.values.FieldConverters;
import dev.aquilacms.cms.items.values.FieldValueException;
import dev.aquilacms.cms.items.values.LinkTargets;
import dev.aquilacms.cms.items.values.ReadContext;
import dev.aquilacms.cms.items.values.ReadMode;
import dev.aquilacms.cms.items.values.RecordErrors;
import dev.aquilacms.cms.items.values.TargetRef;
import dev.aquilacms.cms.items.values.WriteContext;
import dev.aquilacms.cms.records.CmsRecordRegistry;
import dev.aquilacms.cms.records.RawRecord;
import dev.aquilacms.cms.records.RecordCodec;
import dev.aquilacms.cms.records.RecordList;
import dev.aquilacms.cms.service.CmsValidationException;
import dev.aquilacms.cms.service.RichTextSanitizer;
import dev.aquilacms.cms.types.CmsFieldDescriptor;
import dev.aquilacms.cms.types.CmsLabels;
import dev.aquilacms.cms.types.CmsOptionSources;
import dev.aquilacms.cms.types.CmsTypeRegistry;
import dev.aquilacms.core.ExtensionInfo;
import dev.aquilacms.core.Model;
import jakarta.persistence.EntityManager;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.hibernate.Hibernate;
import org.springframework.beans.BeansException;
import org.springframework.beans.PropertyAccessorFactory;
import org.springframework.util.ReflectionUtils;

/**
 * Reads and writes a whole {@link LoadedItem} (entity plus extensions) as a JSON-shaped map, one field converter per
 * field. This is the CMS's whole "reflection" layer, kept to one class: Spring's {@code BeanWrapper} gets and sets a
 * property by name through its getter and setter, and Bean Validation checks the result against the annotations on the
 * fields ({@code @NotBlank}, {@code @Size} and so on).
 */
public class ItemBinder {

    private final CmsTypeRegistry types;
    private final FieldConverters converters;
    private final Validator validator;
    private final EntityManager em;
    private final RichTextSanitizer sanitizer;
    private final CmsLabels labels;
    private final AquilaCmsProperties properties;
    private final CmsOptionSources optionSources;
    private final RecordCodec recordCodec;

    // Constructor injection: Spring supplies each bean. The EntityManager it passes is a shared proxy that uses the
    // current transaction's persistence context (Hibernate's session), so the binder can stay a singleton.
    public ItemBinder(CmsTypeRegistry types, FieldConverters converters, Validator validator, EntityManager em,
            RichTextSanitizer sanitizer, CmsLabels labels, AquilaCmsProperties properties,
            CmsOptionSources optionSources, CmsRecordRegistry records) {
        this.types = types;
        this.converters = converters;
        this.validator = validator;
        this.em = em;
        this.sanitizer = sanitizer;
        this.labels = labels;
        this.properties = properties;
        this.optionSources = optionSources;
        this.recordCodec = new RecordCodec(() -> records);
    }

    /**
     * Every descriptor field keyed by name, in field order, in the shape the API shows. PUBLIC leaves out the fields
     * the public API doesn't show at all ({@link CmsTypeRegistry#inPublicApi}: links to types it doesn't serve).
     */
    public Map<String, Object> read(LoadedItem item, ReadMode mode) {
        ReadContext ctx = new ReadContext(mode, properties.publicBaseUrl(), types, labels);
        Map<String, Object> out = new LinkedHashMap<>();
        for (CmsFieldDescriptor f : mode == ReadMode.PUBLIC ? types.publicFields(item.type()) : item.type().fields()) {
            out.put(f.name(), converters.get(f.type()).read(get(item, f), f, ctx));
        }
        return out;
    }

    /** Every descriptor field in the shape a form would send back (ids for media and links). */
    public Map<String, Object> toRequest(LoadedItem item) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (CmsFieldDescriptor f : item.type().fields()) {
            out.put(f.name(), converters.get(f.type()).toRequest(get(item, f), f));
        }
        return out;
    }

    /** Every descriptor field in the shape a pending edit stores: with the {@code _refs} of its records. */
    Map<String, Object> toDraft(LoadedItem item) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (CmsFieldDescriptor f : item.type().fields()) {
            out.put(f.name(), converters.get(f.type()).toDraft(get(item, f), f));
        }
        return out;
    }

    /** The media and items that the item's lists of records refer to, for "used by" tracking. */
    Set<TargetRef> recordTargets(LoadedItem item) {
        Set<TargetRef> out = new LinkedHashSet<>();
        for (CmsFieldDescriptor f : item.type().fields()) {
            if (f.type() == CmsFieldType.REPEATER) {
                out.addAll(converters.get(f.type()).references(get(item, f), f, types));
            }
        }
        return out;
    }

    /** The value of the item's title field, or null (when it is empty, or the type has no title field). */
    public String title(LoadedItem item) {
        return title(item.entity());
    }

    /** {@link #title(LoadedItem)} for a bare entity, such as a link's target. */
    public String title(Model entity) {
        return LinkTargets.title(types, entity);
    }

    /**
     * Applies a full form to the item. A key the form leaves out counts as {@code null}, because the request is the
     * whole form, not a list of changes.
     *
     * <p>STRICT: every converter error and then every Bean Validation violation (on the entity and on each extension
     * that exists or was created) is collected, and one {@link CmsValidationException} is thrown. LENIENT: unknown keys
     * and bad values are skipped, and nothing is validated. STRICT_EXCEPT_OPTIONS: as STRICT, but an options field
     * accepts any text.
     *
     * <p><b>Contract:</b> on {@link CmsValidationException} the item may be partially modified; the caller must let
     * the transaction roll back or discard the item, never flush it. That is safe because every admin action runs in
     * one {@code @Transactional} service call: an exception leaving it makes Spring roll the transaction back, and
     * Hibernate then never writes the dirty entity. Nothing is saved until the transaction commits, so in-memory edits
     * are only ever a draft.
     *
     * <p>An error inside a list of records has the place in its key: {@code links[1].url}.
     *
     * @return the library media ids that the rich-text fields now embed, also those inside records
     */
    public Set<Long> apply(LoadedItem item, Map<String, Object> data, BindMode mode) {
        return apply(item, data, mode, Map.of());
    }

    /**
     * {@link #apply(LoadedItem, Map, BindMode)} for an item that has a pending edit.
     *
     * @param pending the data of that edit, as it is stored. A record without a class is only accepted if the item
     *                holds it already, in its live values or here ({@link WriteContext#unreadRecords()}).
     */
    public Set<Long> apply(LoadedItem item, Map<String, Object> data, BindMode mode, Map<String, Object> pending) {
        boolean strict = mode != BindMode.LENIENT;
        Map<String, String> errors = new LinkedHashMap<>();
        Set<Long> richTextMedia = new LinkedHashSet<>();
        WriteContext ctx = new WriteContext(em, types, sanitizer, richTextMedia, mode, unreadRecords(item, pending),
                new HashSet<>());

        for (String key : data.keySet()) {
            if (strict && item.type().field(key).isEmpty()) {
                errors.put(key, "unknown field");
            }
        }

        // Convert every value before writing any, so all converter errors are collected in one pass. This does not
        // protect the entity: a failed STRICT apply still writes what converted (see the contract above).
        Map<CmsFieldDescriptor, Object> converted = new LinkedHashMap<>();
        Set<String> refused = new HashSet<>();
        for (CmsFieldDescriptor f : item.type().fields()) {
            try {
                Object value = data.get(f.name());
                converted.put(f, ctx.keepsOption(f, value) ? value : converters.get(f.type()).write(value, f, ctx));
            } catch (FieldValueException e) {
                if (strict) {
                    refused.add(f.name());
                    RecordErrors.of(e).forEach((path, message) -> errors.put(f.name() + path, message));
                }
            }
        }

        converted.forEach((f, value) -> {
            Model owner = ownerFor(item, f, value);
            if (owner == null) {
                return; // an extension row that doesn't exist and has nothing to store
            }
            try {
                PropertyAccessorFactory.forBeanPropertyAccess(owner).setPropertyValue(f.name(), f.nullSafe(value));
                keepUnreadRecords(owner, f, value);
            } catch (BeansException e) {
                if (strict) {
                    errors.put(f.name(), "has the wrong type");
                }
            }
        });

        if (strict) {
            validate(item.entity(), refused, errors);
            item.extensions().forEach(ext -> validate(ext, refused, errors));
            if (!errors.isEmpty()) {
                throw new CmsValidationException(errors);
            }
        }
        return richTextMedia;
    }

    /**
     * Makes the field hold exactly the unread records of {@code value}, which was just given to its setter. The setter
     * may have kept a copy, which has none of them (see {@link #valueOf}). Or it may have refilled the list it had
     * ({@code clear()} and {@code addAll}), which then still has its old ones, so that they could never be removed. If
     * either list has any, the field gets {@code value} itself; if not, the setter has the last word.
     */
    private static void keepUnreadRecords(Model owner, CmsFieldDescriptor f, Object value) {
        if (value instanceof RecordList<?> && (hasUnread(value) || hasUnread(valueOf(owner, f)))) {
            ReflectionUtils.setField(accessible(f), Hibernate.unproxy(owner), value);
        }
    }

    /** Whether the value is a list of records that carries records the CMS could not read. */
    private static boolean hasUnread(Object value) {
        return value instanceof RecordList<?> list && !list.unread().isEmpty();
    }

    /**
     * A field's value from a pending edit, as the edit would be saved today. The records in it may be from before their
     * class gained or lost a field, and so have other keys than the live ones though they say the same. Other fields
     * have no keys inside.
     */
    Object upToDate(Object requestValue, CmsFieldDescriptor f) {
        if (f.type() != CmsFieldType.REPEATER) {
            return requestValue;
        }
        return recordCodec.fromRequest(requestValue, f)
                .map(records -> converters.get(f.type()).toRequest(records, f)).orElse(requestValue);
    }

    /**
     * Runs Bean Validation over an item as it stands (the entity, each extension and the records in them), throwing one
     * {@link CmsValidationException} with every violation. For a row that was not just written through
     * {@link #apply}, such as a draft inserted by a migration or another tool, before it goes live: without this the
     * violation would only surface when Hibernate validates at commit, as an unreadable 500.
     */
    public void validate(LoadedItem item) {
        validate(item, BindMode.STRICT);
    }

    /**
     * {@link #validate(LoadedItem)} without the check that a stored value is still one of its field's options.
     * Hibernate doesn't know that rule, so skipping it can't make the commit fail.
     */
    public void validateExceptOptions(LoadedItem item) {
        validate(item, BindMode.STRICT_EXCEPT_OPTIONS);
    }

    /** Bean Validation on the entity and each extension, then each converter's own check of the stored value. */
    private void validate(LoadedItem item, BindMode mode) {
        Map<String, String> errors = new LinkedHashMap<>();
        validate(item.entity(), Set.of(), errors);
        item.extensions().forEach(ext -> validate(ext, Set.of(), errors));
        // What Bean Validation on the entity doesn't know: options, and everything inside a list of records. apply has
        // no such step, because there the converters check it as they write.
        for (CmsFieldDescriptor f : item.type().fields()) {
            try {
                converters.get(f.type()).check(get(item, f), f, mode);
            } catch (FieldValueException e) {
                RecordErrors.of(e).forEach((path, message) -> errors.putIfAbsent(f.name() + path, message));
            }
        }
        if (!errors.isEmpty()) {
            throw new CmsValidationException(errors);
        }
    }

    /**
     * Violations are keyed by the property path, which for a {@code @CmsField} is exactly the field name; one on a
     * non-CMS property (say {@code publication.slug}) keeps its path. A converter error on the same field wins,
     * also one inside its records.
     */
    private void validate(Model target, Set<String> refused, Map<String, String> errors) {
        for (ConstraintViolation<Model> v : validator.validate(target)) {
            if (!RecordErrors.isAbout(v, refused)) {
                errors.putIfAbsent(v.getPropertyPath().toString(), v.getMessage());
            }
        }
    }

    /**
     * The records the item holds that the CMS can't read ({@link WriteContext#unreadRecords()}): those in its live
     * values first, then those in its pending edit.
     *
     * <p>Must run before the item is modified. One that is in both is listed once, so that a request can't send it
     * twice: the edit's if that has {@code _refs}, which the CMS wrote when it saved the edit. (The live one's may be
     * missing, or old, if something other than the CMS wrote it; the two are otherwise equal.)
     */
    private List<RawRecord> unreadRecords(LoadedItem item, Map<String, Object> pending) {
        List<CmsFieldDescriptor> repeaters =
                item.type().fields().stream().filter(f -> f.type() == CmsFieldType.REPEATER).toList();
        List<RawRecord> out = new ArrayList<>();
        repeaters.forEach(f -> out.addAll(recordCodec.unreadIn((List<?>) get(item, f))));
        List<RawRecord> unmatched = new ArrayList<>(out);
        for (CmsFieldDescriptor f : repeaters) {
            for (RawRecord inEdit : recordCodec.unreadInRequest(pending.get(f.name()), f)) {
                Optional<RawRecord> live = unmatched.stream().filter(r -> r.isSentAs(inEdit.raw())).findFirst();
                if (live.isEmpty()) {
                    out.add(inEdit);
                    continue;
                }
                unmatched.remove(live.get());
                if (!inEdit.refs().isEmpty()) {
                    out.set(out.indexOf(live.get()), inEdit);
                }
            }
        }
        return out;
    }

    /**
     * The object to set the field on: the entity, or the extension that declares the field. Null when that extension
     * has no row and {@code value} is empty, so that nothing needs storing.
     */
    private Model ownerFor(LoadedItem item, CmsFieldDescriptor f, Object value) {
        ExtensionInfo info = extensionOf(item, f);
        if (info == null) {
            return item.entity();
        }
        // The row is only created when the form actually sets something, so an untouched extension stays absent.
        return item.extension(info.extensionClass()).orElseGet(() -> isEmpty(value) ? null : item.extensionOrCreate(info));
    }

    /** The field's current value, from the entity or its extension; null when the extension has no row. */
    private Object get(LoadedItem item, CmsFieldDescriptor f) {
        ExtensionInfo info = extensionOf(item, f);
        Model owner = info == null ? item.entity() : item.extension(info.extensionClass()).orElse(null);
        return owner == null ? null : valueOf(owner, f);
    }

    /**
     * The field's value, through its getter, except for a list of records. That one is read from the Java field, as
     * Hibernate does, because the getter may return a copy ({@code List.copyOf(sections)}). A copy has no unread
     * records, and the next save would erase those the CMS had not seen.
     */
    static Object valueOf(Model owner, CmsFieldDescriptor f) {
        // Called for a list of records too: it loads a value that a site has made lazy.
        Object value = PropertyAccessorFactory.forBeanPropertyAccess(owner).getPropertyValue(f.name());
        // Unproxied, because Hibernate's stand-in for a row (a lazy proxy) never fills its own fields.
        return f.type() == CmsFieldType.REPEATER
                ? ReflectionUtils.getField(accessible(f), Hibernate.unproxy(owner)) : value;
    }

    /** The field's Java field, opened for reflection. */
    private static Field accessible(CmsFieldDescriptor f) {
        ReflectionUtils.makeAccessible(f.field()); // the field is private
        return f.field();
    }

    /** The extension that declares the field, or null when the entity itself does. */
    private static ExtensionInfo extensionOf(LoadedItem item, CmsFieldDescriptor f) {
        for (ExtensionInfo info : item.type().extensions()) {
            if (info.extensionClass().equals(f.owner())) {
                return info;
            }
        }
        return null;
    }

    /** Null or an empty collection: a value that is no reason to create an extension row. */
    private static boolean isEmpty(Object v) {
        return v == null || v instanceof Collection<?> c && c.isEmpty() && !hasUnread(v); // with those it only looks empty
    }
}
