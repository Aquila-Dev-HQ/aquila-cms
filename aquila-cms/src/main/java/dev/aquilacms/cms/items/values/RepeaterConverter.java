package dev.aquilacms.cms.items.values;

import dev.aquilacms.cms.content.CmsFieldType;
import dev.aquilacms.cms.content.LinkRef;
import dev.aquilacms.cms.content.MediaRef;
import dev.aquilacms.cms.content.RecordModel;
import dev.aquilacms.cms.items.BindMode;
import dev.aquilacms.cms.model.MediaAsset;
import dev.aquilacms.cms.records.CmsRecordRegistry;
import dev.aquilacms.cms.records.RawRecord;
import dev.aquilacms.cms.records.RecordCodec;
import dev.aquilacms.cms.records.RecordDescriptor;
import dev.aquilacms.cms.records.RecordList;
import dev.aquilacms.cms.types.CmsFieldDescriptor;
import dev.aquilacms.cms.types.CmsTypeRegistry;
import dev.aquilacms.core.Model;
import jakarta.persistence.EntityManager;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import org.springframework.beans.BeanWrapper;
import org.springframework.beans.BeansException;
import org.springframework.beans.PropertyAccessorFactory;
import org.springframework.beans.factory.ObjectFactory;

/**
 * {@code repeater}: a list of records. It walks the records and hands each inner value to the converter for its kind,
 * so rich text is cleaned and a media id is looked up exactly as at the top level. The shapes of a record:
 *
 * <ul>
 *   <li>read: {@code _type}, {@code _id} and every field in its own read shape;</li>
 *   <li>request: the same keys with ids for media and links, which is also how it is stored.</li>
 * </ul>
 *
 * <p>A record without a class, or that can't be read (a {@link RawRecord}), is shown to the admin with its stored values
 * and {@code "_unknown": true}, plus a {@code _reason} if it has a class. The public API leaves it out. Nothing cleans
 * or checks such a record, so {@link #write} only lets one pass that the item already holds, and then keeps the stored
 * one, not the one that was sent.
 */
public class RepeaterConverter implements FieldConverter {

    // The reserved keys of a record: its type name and its id.
    private static final String TYPE = RecordCodec.TYPE;
    private static final String ID = RecordCodec.ID;

    private final ObjectFactory<FieldConverters> converters;
    private final CmsRecordRegistry records;
    private final Validator validator;
    private final EntityManager em;
    // Only to measure the stored JSON against the field's maximum length (see checkLength).
    private final RecordCodec codec;
    private final RecordReferences references;

    /**
     * @param converters all converters, this one included. Spring could not build either first, so it is given an
     *                   {@code ObjectFactory}: something that fetches the bean when asked, here at the first record
     */
    public RepeaterConverter(ObjectFactory<FieldConverters> converters, CmsRecordRegistry records,
            Validator validator, EntityManager em) {
        this.converters = converters;
        this.records = records;
        this.validator = validator;
        this.em = em;
        this.codec = new RecordCodec(() -> records);
        this.references = new RecordReferences(converters, records);
    }

    @Override
    public Set<CmsFieldType> types() {
        return Set.of(CmsFieldType.REPEATER);
    }

    // ---- reading ------------------------------------------------------------------------------------------------

    /**
     * Each record as a map in its read shape. The public API gets neither the unread records nor the inner fields it
     * doesn't serve.
     */
    @Override
    public Object read(Object entityValue, CmsFieldDescriptor f, ReadContext ctx) {
        boolean isPublic = ctx.mode() == ReadMode.PUBLIC;
        List<Object> out = new ArrayList<>();
        for (Object record : RecordList.withUnread((List<?>) entityValue)) {
            if (record instanceof RawRecord unread) {
                if (!isPublic) {
                    out.add(unread.forAdmin());
                }
            } else {
                out.add(toMap((RecordModel) record, inner -> !isPublic || ctx.types().inPublicApi(inner),
                        (value, inner) -> converter(inner).read(toEntities(value, inner), inner, ctx)));
            }
        }
        return out;
    }

    /** The stored shape without {@code _refs}, which is the CMS's own note and would make equal values differ. */
    @Override
    public Object toRequest(Object entityValue, CmsFieldDescriptor f) {
        List<Object> out = new ArrayList<>();
        for (Object record : RecordList.withUnread((List<?>) entityValue)) {
            out.add(record instanceof RawRecord unread ? unread.withoutRefs() : toMap((RecordModel) record,
                    inner -> true, (value, inner) -> innerToRequest(value, inner, FieldConverter::toRequest)));
        }
        return out;
    }

    /** With {@code _refs}: the class of a record that is only in the edit may go before the edit is published. */
    @Override
    public Object toDraft(Object entityValue, CmsFieldDescriptor f) {
        List<Object> out = new ArrayList<>();
        for (Object entry : RecordList.withUnread((List<?>) entityValue)) {
            if (entry instanceof RawRecord unread) {
                out.add(unread.raw());
                continue;
            }
            RecordModel record = (RecordModel) entry;
            Map<String, Object> stored = toMap(record, inner -> true,
                    (value, inner) -> innerToRequest(value, inner, FieldConverter::toDraft));
            RecordCodec.putRefs(record, stored);
            out.add(stored);
        }
        return out;
    }

    /** What the records refer to, at any depth; an unread one through its stored {@code _refs}. */
    @Override
    public Set<TargetRef> references(Object entityValue, CmsFieldDescriptor f, CmsTypeRegistry types) {
        return references.in((List<?>) entityValue, types);
    }

    /** Turns the value of one inner field into the shape that is being built. */
    private interface InnerValue {
        Object convert(Object value, CmsFieldDescriptor inner);
    }

    /**
     * The record as an ordered map: {@code _type}, {@code _id}, then every field that {@code shown} accepts, each
     * converted by {@code inner}.
     */
    private Map<String, Object> toMap(RecordModel record, Function<CmsFieldDescriptor, Boolean> shown,
            InnerValue inner) {
        RecordDescriptor type = records.forClass(record.getClass());
        BeanWrapper bean = PropertyAccessorFactory.forBeanPropertyAccess(record);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put(TYPE, type.name());
        out.put(ID, record.getRecordId());
        for (CmsFieldDescriptor f : type.fields()) {
            if (shown.apply(f)) {
                out.put(f.name(), inner.convert(bean.getPropertyValue(f.name()), f));
            }
        }
        return out;
    }

    /** One of a converter's request shapes, so that a method reference can choose it. */
    private interface Shape {
        Object of(FieldConverter converter, Object value, CmsFieldDescriptor f);
    }

    /**
     * One inner value as a form would send it.
     *
     * @param shape which of the converters' two request shapes: {@code toRequest} or {@code toDraft}
     */
    private Object innerToRequest(Object value, CmsFieldDescriptor f, Shape shape) {
        return switch (f.type()) {
            // A record has the ids at hand; the converters would want the entities, a query each.
            case MEDIA, LINK -> value == null ? null : idOf(value);
            case MEDIA_LIST, LINKS -> each(value, RepeaterConverter::idOf);
            default -> shape.of(converter(f), value, f);
        };
    }

    /**
     * The converters for media and links work with entities, which a record doesn't hold. One that has been deleted is
     * null here, and so not shown.
     */
    private Object toEntities(Object value, CmsFieldDescriptor f) {
        return switch (f.type()) {
            case MEDIA, LINK -> value == null ? null : find(value, f);
            case MEDIA_LIST, LINKS -> each(value, ref -> find(ref, f));
            default -> value;
        };
    }

    // em.find is "SELECT by primary key"; one that is already loaded in this transaction costs no query.
    private Object find(Object ref, CmsFieldDescriptor f) {
        Class<?> target = ref instanceof MediaRef ? MediaAsset.class : f.linkTarget();
        return em.find(target, idOf(ref));
    }

    /** The id that a {@link MediaRef} or a {@link LinkRef} holds. */
    private static Long idOf(Object ref) {
        return ref instanceof MediaRef media ? media.id() : ((LinkRef<?>) ref).id();
    }

    /**
     * A new list with {@code change} applied to every element. A null element stays null; a null list gives an empty
     * one.
     */
    private static List<Object> each(Object list, Function<Object, Object> change) {
        List<Object> out = new ArrayList<>();
        if (list != null) {
            ((List<?>) list).forEach(e -> out.add(e == null ? null : change.apply(e)));
        }
        return out;
    }

    /** The converter for an inner field's type. */
    private FieldConverter converter(CmsFieldDescriptor f) {
        return converters.getObject().get(f.type());
    }

    // ---- writing ------------------------------------------------------------------------------------------------

    /**
     * A new {@link RecordList}. When strict, every problem in it is collected into one {@link RecordErrors}. When
     * lenient, a bad inner value is skipped and its record kept; only a record that can't be made at all is left out.
     */
    @Override
    public Object write(Object requestValue, CmsFieldDescriptor f, WriteContext ctx) {
        RecordList<Object> out = new RecordList<>();
        if (requestValue == null) {
            return out;
        }
        if (!(requestValue instanceof List<?> sent)) {
            throw new RecordErrors("must be a list of records");
        }
        Map<String, String> errors = new LinkedHashMap<>();
        for (int i = 0; i < sent.size(); i++) {
            try {
                Object record = writeRecord(sent.get(i), f, ctx);
                if (record instanceof RawRecord unread) {
                    out.addUnread(unread);
                } else {
                    out.add(record);
                }
            } catch (RecordErrors e) {
                String at = "[" + i + "]";
                e.errors().forEach((path, message) -> errors.put(at + path, message));
            }
        }
        if (ctx.mode() == BindMode.LENIENT) {
            return out;
        }
        if (!errors.isEmpty()) {
            throw new RecordErrors(errors);
        }
        checkLength(out, f);
        return out;
    }

    /** The record as an object of its class, or the stored {@link RawRecord} it stands for. */
    private Object writeRecord(Object sent, CmsFieldDescriptor list, WriteContext ctx) {
        if (!(sent instanceof Map<?, ?> values)) {
            throw new RecordErrors("must be a record");
        }
        Map<String, String> errors = new LinkedHashMap<>();
        // Asked first and whatever the record says of itself: a replayed draft carries no "_unknown".
        Optional<RawRecord> stored = ctx.unreadRecords().stream().filter(r -> r.isSentAs(values)).findFirst();
        if (stored.isPresent()) {
            claimId(stored.get().id(), ctx, errors);
            throwIfAny(errors, ctx);
            if (stored.get().id() == null) {
                ctx.unreadRecords().remove(stored.get()); // no id to claim, so this is what keeps it from coming twice
            }
            return stored.get();
        }

        RecordDescriptor type = typeOf(values.get(TYPE), list);
        RecordModel record = RecordCodec.newRecord(type, sentId(values.get(ID), errors));
        claimId(record.getRecordId(), ctx, errors);
        Set<Long> richTextMedia = new LinkedHashSet<>();
        WriteContext inside = ctx.withRichTextMedia(richTextMedia);
        Set<String> refused = new HashSet<>();
        BeanWrapper bean = PropertyAccessorFactory.forBeanPropertyAccess(record);
        for (CmsFieldDescriptor f : type.fields()) {
            // Without a key the field keeps its default, as when a stored record is read: the class may have gained the
            // field after a draft was saved. A form sends every key, so clearing a field arrives as null.
            if (!values.containsKey(f.name())) {
                continue;
            }
            try {
                writeInner(values.get(f.name()), f, bean, inside);
            } catch (FieldValueException e) {
                refused.add(f.name());
                RecordErrors.of(e).forEach((path, message) -> errors.put("." + f.name() + path, message));
            }
        }
        if (ctx.mode() != BindMode.LENIENT) {
            validate(record, refused, errors);
        }
        throwIfAny(errors, ctx);
        ctx.richTextMedia().addAll(richTextMedia); // so a record around this one gets them too, and then the item
        references.note(record, richTextMedia, ctx.types());
        return record;
    }

    /**
     * Converts one inner value and sets it on the record. Throws {@link FieldValueException} when the converter refuses
     * the value, when the setter throws, or when the record's class copied a list and so lost its unread records.
     */
    private void writeInner(Object requestValue, CmsFieldDescriptor f, BeanWrapper bean, WriteContext ctx) {
        Object value = ctx.keepsOption(f, requestValue) ? requestValue
                : toRefs(converter(f).write(requestValue, f, ctx), f);
        try {
            bean.setPropertyValue(f.name(), f.nullSafe(value));
        } catch (BeansException e) { // the setter threw
            throw new FieldValueException("has the wrong type");
        }
        String lost = RecordCodec.lostByCopying(value, bean, f.name());
        if (lost != null) {
            throw new FieldValueException(lost);
        }
    }

    /** The reverse of {@link #toEntities}: the media and link converters return entities, and a record holds ids. */
    private static Object toRefs(Object written, CmsFieldDescriptor f) {
        return switch (f.type()) {
            case MEDIA -> written == null ? null : new MediaRef(((MediaAsset) written).getId());
            case LINK -> written == null ? null : new LinkRef<>(((Model) written).getId());
            case MEDIA_LIST -> each(written, m -> new MediaRef(((MediaAsset) m).getId()));
            case LINKS -> each(written, m -> new LinkRef<>(((Model) m).getId()));
            default -> written;
        };
    }

    /**
     * The record type that {@code _type} names. A list of a single type may leave it out; an unknown name, or one this
     * list doesn't allow, is refused.
     */
    private RecordDescriptor typeOf(Object name, CmsFieldDescriptor list) {
        if (name == null) {
            if (list.mixed()) {
                throw new RecordErrors(TYPE + " is missing");
            }
            return records.get(list.records().getFirst());
        }
        RecordDescriptor type = records.find(name.toString())
                .orElseThrow(() -> new RecordErrors("unknown record type '" + name + "'"));
        if (!list.records().contains(type.name())) {
            throw new RecordErrors("a record of type '" + name + "' is not allowed in this list");
        }
        return type;
    }

    /** Null when none was sent: the new record then keeps the id it made for itself. */
    private static String sentId(Object id, Map<String, String> errors) {
        if (id == null || id instanceof String s && s.isBlank()) {
            return null;
        }
        if (!(id instanceof String s)) {
            errors.put("." + ID, "must be text");
            return null;
        }
        return s;
    }

    /**
     * Marks the id as used in this item, and notes an error about the record itself if another record already has it.
     * Null claims nothing.
     */
    private static void claimId(String id, WriteContext ctx, Map<String, String> errors) {
        if (id != null && !ctx.recordIds().add(id)) {
            errors.put("", "has the same " + ID + " as another record of this item");
        }
    }

    /**
     * Bean Validation, on the record as on an entity. Hibernate doesn't do this at commit, as it does for the entity: to
     * it the list is one column. A path is empty for a constraint on the class itself.
     */
    private void validate(RecordModel record, Set<String> refused, Map<String, String> errors) {
        for (ConstraintViolation<RecordModel> v : validator.validate(record)) {
            if (!RecordErrors.isAbout(v, refused)) {
                String path = v.getPropertyPath().toString();
                errors.putIfAbsent(path.isEmpty() ? "" : "." + path, v.getMessage());
            }
        }
    }

    /** Throws the errors collected so far as one {@link RecordErrors}. A lenient write never throws. */
    private static void throwIfAny(Map<String, String> errors, WriteContext ctx) {
        if (!errors.isEmpty() && ctx.mode() != BindMode.LENIENT) {
            throw new RecordErrors(errors);
        }
    }

    /**
     * The rules inside records, for a list that didn't just come through {@link #write}: a draft from before the record
     * class got a constraint, or one a migration inserted. Unread records are passed over, as when writing.
     */
    @Override
    public void check(Object entityValue, CmsFieldDescriptor list, BindMode mode) {
        Map<String, String> errors = new LinkedHashMap<>();
        List<Object> all = RecordList.withUnread((List<?>) entityValue);
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i) instanceof RecordModel record) {
                String at = "[" + i + "]"; // counts the unread ones too, because the admin shows them
                errorsIn(record, mode).forEach((path, message) -> errors.put(at + path, message));
            }
        }
        if (!errors.isEmpty()) {
            throw new RecordErrors(errors);
        }
    }

    /**
     * What is wrong in one record, by path: Bean Validation on the record, then each inner field's own
     * {@link FieldConverter#check}, which is how a list inside the record is reached.
     */
    private Map<String, String> errorsIn(RecordModel record, BindMode mode) {
        Map<String, String> errors = new LinkedHashMap<>();
        validate(record, Set.of(), errors);
        BeanWrapper bean = PropertyAccessorFactory.forBeanPropertyAccess(record);
        for (CmsFieldDescriptor f : records.forClass(record.getClass()).fields()) {
            try {
                converter(f).check(bean.getPropertyValue(f.name()), f, mode);
            } catch (FieldValueException e) {
                RecordErrors.of(e).forEach((path, message) -> errors.putIfAbsent("." + f.name() + path, message));
            }
        }
        return errors;
    }

    /**
     * Only for the entity's own list; one inside a record has no column, and its text counts in the outer list's. This
     * comes after every record has got its {@code _refs}, because those take room in the column as well.
     */
    private void checkLength(RecordList<?> list, CmsFieldDescriptor f) {
        String json = f.maxLength() == null ? null : codec.encode(list);
        if (json != null && json.length() > f.maxLength()) {
            throw new RecordErrors("is too long: " + json.length() + " of at most " + f.maxLength() + " characters");
        }
    }
}
