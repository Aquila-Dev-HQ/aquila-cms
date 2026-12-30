package dev.aquilacms.cms.records;

import dev.aquilacms.cms.content.CmsField;
import dev.aquilacms.cms.content.CmsFieldType;
import dev.aquilacms.cms.content.CmsRecordBase;
import dev.aquilacms.cms.content.LinkRef;
import dev.aquilacms.cms.content.MediaRef;
import dev.aquilacms.cms.content.RecordModel;
import dev.aquilacms.cms.types.CmsFieldDescriptor;
import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.BeanWrapper;
import org.springframework.beans.BeansException;
import org.springframework.beans.PropertyAccessorFactory;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.util.ReflectionUtils;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * Turns a list of records into the JSON text its column holds, and back:
 * {@code [{"_type": "author-link", "_id": "k3f9x2ab41qz", "label": "Website", ...}]}. Names starting with {@code _}
 * are the CMS's own; the rest are the record class's {@link CmsField} fields, in the shape a request has: media and
 * links as ids, dates as ISO text, an enum by its constant's name, a list of records as a list of such objects.
 *
 * <p>Reading never fails because the code has changed since the record was stored. A key without a field is dropped, and
 * a field without a key keeps its default. A record whose class has gone, or with a value that doesn't fit its field,
 * is not shown but kept as it is (see {@link RecordList}). A value only fits if nothing of it is lost: {@code 1.5} is
 * not read into an {@code Integer}, because the next save would store {@code 1}.
 */
public class RecordCodec {

    private static final Logger log = LoggerFactory.getLogger(RecordCodec.class);

    // The CMS's own mapper, as in RevisionService: the host's may use another naming strategy, and stored JSON must not
    // depend on it. By default Jackson reads 1.50 as a double, which rounds long decimals; this keeps every digit.
    // It only reads and writes plain maps and lists. The step to and from a field's Java type is made here, because
    // Jackson converts generously (text to numbers, 1.5 to 1, a number to the enum constant at that place).
    private static final JsonMapper MAPPER = JsonMapper.builder()
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
            .build();
    private static final TypeReference<List<Map<String, Object>>> RECORDS = new TypeReference<>() {};

    // The CMS's own keys in a stored record: its record type name, its id, and the media and items it refers to.
    public static final String TYPE = "_type";
    public static final String ID = "_id";
    static final String REFS = "_refs";

    // Package-private in RecordModel, on purpose (see there).
    private static final Method SET_RECORD_ID = hidden("setRecordId", String.class);
    private static final Method GET_REFS = hidden("getStoredRefs");
    private static final Method SET_REFS = hidden("setStoredRefs", Map.class);

    private final Supplier<CmsRecordRegistry> registry;

    /**
     * @param registry asked only when there is a record to write or read: a codec is made while Hibernate starts, and
     *                 the registry is built from what Hibernate mapped, so it comes later
     */
    public RecordCodec(Supplier<CmsRecordRegistry> registry) {
        this.registry = registry;
    }

    /**
     * The JSON for the list, with the unread records of a {@link RecordList} in their places; {@code null} if there is
     * nothing to store, which the column holds as SQL null.
     */
    public String encode(List<?> records) {
        return encode(records, (List<String>) null);
    }

    /**
     * {@link #encode(List)} for a {@code List<elementType>}, refusing a record of a class that list may not hold. Java
     * lets a subclass in, but the record would be stored under a name the list doesn't know, and be out of sight when it
     * is read again. Lists inside records are always checked, because their field says what they hold.
     */
    public String encode(List<?> records, Class<?> elementType) {
        // Without records there is nothing to check, and the registry may not be there yet.
        return encode(records, records == null || records.isEmpty() ? null
                : registry.get().namesFor("A list to store", elementType));
    }

    /** The JSON for the list, or null when it holds no record, read or unread. {@code names} is null not to check. */
    private String encode(List<?> records, List<String> names) {
        List<?> stored = toStored(records, names);
        return stored.isEmpty() ? null : MAPPER.writeValueAsString(stored);
    }

    /**
     * The records in the JSON, in a new list the caller may change; an empty one for {@code null}.
     *
     * @throws IllegalStateException if it isn't a list of records at all. The CMS never writes that, so something else
     *                               did, and dropping it would lose it at the next save.
     */
    public <T> RecordList<T> decode(String json, Class<T> elementType) {
        if (json == null) {
            return new RecordList<>();
        }
        List<String> names = registry.get().namesFor("A stored list", elementType);
        try {
            List<Map<String, Object>> stored = MAPPER.readValue(json, RECORDS);
            if (stored == null) { // the JSON word null, which is not SQL's
                throw new DoesNotFitException("is not a list of records");
            }
            return fromStored(stored, names, elementType.isAnnotationPresent(CmsRecordBase.class));
        } catch (JacksonException | DoesNotFitException e) { // Jackson's own message would not say what was being read
            throw new IllegalStateException("A stored list of " + elementType.getName() + " can't be read: the column "
                    + "does not hold a list of records (a JSON array of objects). Correct the value in the database", e);
        }
    }

    /**
     * The records in a list that can't be read, those inside other records included, for whoever has to decide whether
     * such a record in a request is an old one.
     */
    public List<RawRecord> unreadIn(List<?> records) {
        List<RawRecord> out = new ArrayList<>();
        for (Object record : RecordList.withUnread(records)) {
            if (record instanceof RawRecord unread) {
                out.add(unread);
                continue;
            }
            BeanWrapper bean = PropertyAccessorFactory.forBeanPropertyAccess(record);
            for (CmsFieldDescriptor f : registry.get().forClass(record.getClass()).fields()) {
                if (f.type() == CmsFieldType.REPEATER) {
                    out.addAll(unreadIn((List<?>) bean.getPropertyValue(f.name())));
                }
            }
        }
        return out;
    }

    /**
     * The records in a list that is still JSON-shaped, as in a pending edit. Empty if it isn't a list of records at all,
     * because the field was of another kind when the edit was saved.
     */
    public Optional<List<?>> fromRequest(Object requestValue, CmsFieldDescriptor f) {
        try {
            return Optional.of((List<?>) fromStored(requestValue, f));
        } catch (DoesNotFitException e) {
            return Optional.empty();
        }
    }

    /** {@link #unreadIn(List)} for such a list. */
    public List<RawRecord> unreadInRequest(Object requestValue, CmsFieldDescriptor f) {
        return fromRequest(requestValue, f).map(this::unreadIn).orElse(List.of());
    }

    /** A new record of this type; with {@code id} null it keeps the id it made for itself. */
    public static RecordModel newRecord(RecordDescriptor type, String id) {
        RecordModel record = BeanUtils.instantiateClass(type.recordClass());
        if (id != null) {
            ReflectionUtils.invokeMethod(SET_RECORD_ID, record, id);
        }
        return record;
    }

    /**
     * Gives the record its {@code _refs}: the media and items it refers to, kept for the time its class may be gone.
     * Null stores none.
     */
    public static void setRefs(RecordModel record, Map<String, Object> refs) {
        ReflectionUtils.invokeMethod(SET_REFS, record, refs);
    }

    /** Adds the record's {@code _refs}, if it has any, to its stored values. */
    public static void putRefs(RecordModel record, Map<String, Object> stored) {
        Object refs = ReflectionUtils.invokeMethod(GET_REFS, record);
        if (refs != null) {
            stored.put(REFS, refs);
        }
    }

    /**
     * A class may copy the list it is given or gives, as in {@code this.links = new ArrayList<>(links)}, and the copy
     * has no unread records: the next save of the item would erase them, although nobody touched the list. Call this
     * after setting a list, to refuse that.
     *
     * @param set  what was set; anything but a {@link RecordList} with unread records is fine
     * @param bean the object with the property it was set on
     * @return what is wrong, or null if nothing was lost
     */
    public static String lostByCopying(Object set, BeanWrapper bean, String property) {
        if (!(set instanceof RecordList<?> list) || list.unread().isEmpty()
                || bean.getPropertyValue(property) instanceof RecordList<?> got && got.unread().equals(list.unread())) {
            return null;
        }
        return "holds a record that can't be read, which would be lost because the getter or setter in "
                + bean.getWrappedClass().getSimpleName() + " copies the list; make it use the list itself";
    }

    // ---- writing ------------------------------------------------------------------------------------------------

    /**
     * The list as the maps that become JSON, with an unread record wherever one belongs, exactly as it was stored.
     *
     * @param names the record type names the list may hold, or null not to check
     */
    private List<Map<String, Object>> toStored(List<?> records, List<String> names) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Object record : RecordList.withUnread(records)) {
            out.add(record instanceof RawRecord unread ? unread.raw() : toStored((RecordModel) record, names));
        }
        return out;
    }

    /**
     * One record as a map: {@code _type}, {@code _id}, each field in display order, then {@code _refs} if it has any.
     * Throws an {@code IllegalArgumentException} for a class the registry doesn't have, or that the list may not hold.
     */
    private Map<String, Object> toStored(RecordModel record, List<String> names) {
        RecordDescriptor type = registry.get().forClass(record.getClass());
        if (names != null && !names.contains(type.name())) {
            throw new IllegalArgumentException(record.getClass().getName() + " can't be stored in this list of records, "
                    + "which holds: " + String.join(", ", names));
        }
        // A BeanWrapper reads and writes an object's properties by name, through its getters and setters.
        BeanWrapper bean = PropertyAccessorFactory.forBeanPropertyAccess(record);
        Map<String, Object> out = new LinkedHashMap<>(); // keeps the order, so equal records give equal text
        out.put(TYPE, type.name());
        out.put(ID, record.getRecordId());
        for (CmsFieldDescriptor f : type.fields()) {
            out.put(f.name(), toStored(bean.getPropertyValue(f.name()), f));
        }
        putRefs(record, out);
        return out;
    }

    /** One field's value. A list that is null is stored as an empty one, which is how it is read back. */
    private Object toStored(Object value, CmsFieldDescriptor f) {
        return switch (f.type()) {
            case TAGS -> eachToStored(value, tag -> tag);
            case MEDIA_LIST -> eachToStored(value, RecordCodec::toId);
            case LINKS -> eachToStored(value, RecordCodec::toId);
            case REPEATER -> toStored((List<?>) value, f.records());
            default -> value == null ? null : switch (f.type()) {
                // As a BigDecimal, since JSON has no NaN or -0.0: the first is refused here instead of not being
                // readable later, the second becomes 0.0.
                case NUMBER -> value instanceof Double d ? BigDecimal.valueOf(d) : value;
                case DATE, DATE_TIME -> value.toString();
                case SELECT -> value instanceof Enum<?> e ? e.name() : value;
                case MEDIA, LINK -> toId(value);
                default -> value;
            };
        };
    }

    /** The elements of a list field, each converted unless it is null; a null list gives an empty one. */
    private static List<Object> eachToStored(Object list, Function<Object, Object> toStored) {
        List<Object> out = new ArrayList<>();
        if (list != null) {
            ((List<?>) list).forEach(e -> out.add(e == null ? null : toStored.apply(e)));
        }
        return out;
    }

    /** The id that a {@link MediaRef} or a {@link LinkRef} holds. */
    private static Object toId(Object ref) {
        return ref instanceof MediaRef media ? media.id() : ((LinkRef<?>) ref).id();
    }

    // ---- reading ------------------------------------------------------------------------------------------------

    /** A stored value is not something its field can hold. The message says why, without naming the field. */
    private static class DoesNotFitException extends RuntimeException {
        DoesNotFitException(String message) {
            super(message);
        }
    }

    /**
     * The stored list as a {@link RecordList}: the records that can be read as objects, the others as unread ones in
     * their places. An entry that isn't a JSON object at all makes the whole list not fit.
     *
     * @param names the record type names the list may hold
     * @param mixed whether it may hold several, so that each record must say which it is
     */
    @SuppressWarnings("unchecked") // a record of one of these names is a T: that is how the names were found
    private <T> RecordList<T> fromStored(List<?> stored, List<String> names, boolean mixed) {
        RecordList<T> out = new RecordList<>();
        for (Object entry : stored) {
            if (!(entry instanceof Map<?, ?> map)) {
                throw new DoesNotFitException("is not a list of records");
            }
            Object record = fromStored((Map<String, Object>) map, names, mixed);
            if (record instanceof RawRecord unread) {
                out.addUnread(unread);
            } else {
                out.add((T) record);
            }
        }
        return out;
    }

    /** The record as an object of its class, or a {@link RawRecord}. */
    @SuppressWarnings("unchecked")
    private Object fromStored(Map<String, Object> stored, List<String> names, boolean mixed) {
        Object name = stored.get(TYPE);
        if (name == null && mixed) {
            return unread(stored, TYPE + ": is missing");
        }
        if (name != null && !names.contains(name)) {
            return unread(stored, null);
        }
        RecordDescriptor type = registry.get().get(name == null ? names.getFirst() : (String) name);
        RecordModel record = newRecord(type, stored.get(ID) instanceof String id ? id : null);
        if (stored.get(REFS) instanceof Map<?, ?> refs) {
            ReflectionUtils.invokeMethod(SET_REFS, record, refs);
        }
        BeanWrapper bean = PropertyAccessorFactory.forBeanPropertyAccess(record);
        for (CmsFieldDescriptor f : type.fields()) {
            Object value = stored.get(f.name());
            // A field added to the class since the record was stored has no key: it keeps its default. So does an int
            // whose stored value is null, from when it was an Integer.
            if (!stored.containsKey(f.name()) || value == null && f.javaType().isPrimitive()) {
                continue;
            }
            try {
                Object read = fromStored(value, f);
                bean.setPropertyValue(f.name(), read);
                // The record around such a list is kept whole, as unread itself.
                String lost = lostByCopying(read, bean, f.name());
                if (lost != null) {
                    throw new DoesNotFitException(lost);
                }
            } catch (DoesNotFitException e) {
                return unreadable(stored, type, f, e.getMessage());
            } catch (BeansException e) { // the setter threw; its message may quote the value
                return unreadable(stored, type, f,
                        oneLine(NestedExceptionUtils.getMostSpecificCause(e).getMessage(), 200));
            }
        }
        return record;
    }

    /** The record kept as unread because of this field's value. The problem is logged the first time for the field. */
    private RawRecord unreadable(Map<String, Object> stored, RecordDescriptor type, CmsFieldDescriptor f,
            String problem) {
        String field = type.recordClass().getName() + "." + f.name();
        if (registry.get().isFirstUnreadable(field)) {
            log.warn("{}: a stored record can't be read because of this field: {}. The CMS keeps such records as they "
                    + "are but does not show them to code or in the public API, until the class fits the data again. "
                    + "This is logged once per field", field, problem);
        }
        return unread(stored, f.name() + ": " + problem);
    }

    /** The stored map as a {@link RawRecord}; {@code reason} is null when the list has no class of its name. */
    private static RawRecord unread(Map<String, Object> stored, String reason) {
        return new RawRecord(stored.get(TYPE) instanceof String type ? type : null,
                stored.get(ID) instanceof String id ? id : null, reason, stored);
    }

    /** One field's value as the field's Java type. */
    private Object fromStored(Object stored, CmsFieldDescriptor f) {
        return switch (f.type()) {
            case TAGS -> eachFromStored(stored, tag -> expect(String.class, tag, "text"));
            case MEDIA_LIST -> eachFromStored(stored, id -> new MediaRef(id(id)));
            case LINKS -> eachFromStored(stored, id -> new LinkRef<>(id(id)));
            case REPEATER -> fromStored(list(stored), f.records(), f.mixed());
            default -> stored == null ? null : switch (f.type()) {
                case NUMBER -> number(stored, f.javaType());
                case BOOLEAN -> expect(Boolean.class, stored, "true or false");
                case DATE -> parse(stored, LocalDate::parse, "a date (yyyy-MM-dd)");
                case DATE_TIME -> parse(stored, Instant::parse, "an ISO-8601 date-time with offset");
                case SELECT -> f.enumType() == null ? expect(String.class, stored, "text") : constant(stored, f);
                case MEDIA -> new MediaRef(id(stored));
                case LINK -> new LinkRef<>(id(stored));
                default -> expect(String.class, stored, "text");
            };
        };
    }

    /** The elements of a stored list, each converted unless it is null; a stored null gives an empty list. */
    private static List<Object> eachFromStored(Object stored, Function<Object, Object> fromStored) {
        List<Object> out = new ArrayList<>();
        list(stored).forEach(e -> out.add(e == null ? null : fromStored.apply(e)));
        return out;
    }

    /** The stored value as a list, null as an empty one; anything else does not fit. */
    private static List<?> list(Object stored) {
        return stored == null ? List.of() : expect(List.class, stored, "a list");
    }

    /** The stored value as this type, or a {@link DoesNotFitException} saying it "is not" {@code expected}. */
    private static <T> T expect(Class<T> type, Object stored, String expected) {
        if (!type.isInstance(stored)) {
            throw new DoesNotFitException("is not " + expected);
        }
        return type.cast(stored);
    }

    /** Stored text parsed as a date or date-time; text the parser refuses does not fit. */
    private static Object parse(Object stored, Function<String, Object> parser, String expected) {
        try {
            return parser.apply(expect(String.class, stored, expected));
        } catch (DateTimeException e) {
            throw new DoesNotFitException("is not " + expected);
        }
    }

    /** The enum constant with exactly this name: not the one at that position, and not ignoring case. */
    private static Object constant(Object stored, CmsFieldDescriptor f) {
        Enum<?>[] constants = f.enumType().getEnumConstants();
        for (Enum<?> e : constants) {
            if (e.name().equals(stored)) {
                return e;
            }
        }
        throw new DoesNotFitException("'" + oneLine(stored, 40) + "' is not one of "
                + Arrays.stream(constants).map(Enum::name).collect(Collectors.joining(", ")));
    }

    /** The start of a text that may be long and have line breaks, for a message that is logged and shown in the admin. */
    private static String oneLine(Object text, int max) {
        String line = String.valueOf(text).replaceAll("[\\s\\p{Cntrl}\\u2028\\u2029]+", " ").strip();
        // Counted in whole characters: an emoji is two chars, which substring alone could cut in half.
        return line.codePointCount(0, line.length()) <= max ? line
                : line.substring(0, line.offsetByCodePoints(0, max)) + "…";
    }

    /** A stored media or item id; it does not fit unless it is a whole number that a long can hold. */
    private static long id(Object stored) {
        return (Long) number(stored, long.class);
    }

    /** JSON has one kind of number; this makes it the field's own, if that can hold exactly the same number. */
    private static Object number(Object stored, Class<?> type) {
        BigDecimal exact = new BigDecimal(expect(Number.class, stored, "a number").toString());
        if (type == BigDecimal.class) {
            return exact;
        }
        if (type == Double.class || type == double.class) {
            double d = exact.doubleValue();
            if (Double.isInfinite(d) || BigDecimal.valueOf(d).compareTo(exact) != 0) {
                throw new DoesNotFitException("has more digits than a Double can hold");
            }
            return d;
        }
        try {
            // The Exact variants throw instead of dropping a fraction or wrapping around.
            return type == Long.class || type == long.class
                    ? (Object) exact.longValueExact() : (Object) exact.intValueExact();
        } catch (ArithmeticException e) {
            throw new DoesNotFitException("is not a whole number, or is too large");
        }
    }

    /** Finds one of {@link RecordModel}'s package-private methods and makes it callable from here. */
    private static Method hidden(String name, Class<?>... parameters) {
        Method method = ReflectionUtils.findMethod(RecordModel.class, name, parameters);
        ReflectionUtils.makeAccessible(method);
        return method;
    }
}
