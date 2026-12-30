package dev.aquilacms.cms.records;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * A stored record that can't be made into an object, kept exactly as it was stored: its class has gone from the code, or
 * one of its values no longer fits its field. A {@link RecordList} carries these beside the records it shows, so that
 * saving the item doesn't lose them.
 *
 * @param type   the record type name it was stored under; null if it had none
 * @param id     its {@code _id}; null if it had none
 * @param reason null when this list has no class of that name; otherwise the field and what is wrong with its value, as
 *               in {@code tone: 'LOUD' is not one of CALM}
 * @param raw    everything that was stored, {@code _type}, {@code _id} and {@code _refs} included
 */
public record RawRecord(String type, String id, String reason, Map<String, Object> raw) {

    // Only in what the admin gets: never stored.
    private static final String UNKNOWN = "_unknown";
    private static final String REASON = "_reason";
    private static final Set<String> NOT_CONTENT = Set.of(RecordCodec.REFS, UNKNOWN, REASON);

    /** Keeps its own unmodifiable copy of {@code raw}, in the stored order of the keys. */
    public RawRecord {
        // Not Map.copyOf, which refuses null values and loses the order of the keys.
        raw = Collections.unmodifiableMap(new LinkedHashMap<>(raw));
    }

    /** The stored {@code _refs}, which cover everything in the record, also records inside it; empty if it has none. */
    public Map<?, ?> refs() {
        return raw.get(RecordCodec.REFS) instanceof Map<?, ?> refs ? refs : Map.of();
    }

    /** The stored values, {@code _type} and {@code _id} included, but no {@code _refs}, also not of records inside. */
    public Map<String, Object> withoutRefs() {
        return content(raw);
    }

    /** {@link #withoutRefs()} plus {@code "_unknown": true}, and the {@link #reason} as {@code _reason} if any. */
    public Map<String, Object> forAdmin() {
        Map<String, Object> out = withoutRefs();
        out.put(UNKNOWN, true);
        if (reason != null) {
            out.put(REASON, reason);
        }
        return out;
    }

    /**
     * Whether a record in a request is this one, unchanged: the same keys with the same values, {@code _type} and
     * {@code _id} among them, whatever it says under the names the CMS adds or hides ({@code _unknown},
     * {@code _reason}, {@code _refs}).
     *
     * <p>Numbers are compared as doubles, because that is what a browser makes of them: a long decimal comes back
     * rounded, though nobody changed it. That is safe as long as the caller keeps this record and not the one sent.
     */
    public boolean isSentAs(Map<?, ?> sent) {
        return same(content(raw), content(sent));
    }

    /** A copy without {@code _refs}, {@code _unknown} and {@code _reason}, also in the records inside this one. */
    private static Map<String, Object> content(Map<?, ?> record) {
        Map<String, Object> out = new LinkedHashMap<>();
        record.forEach((key, value) -> {
            if (!NOT_CONTENT.contains(key)) {
                out.put((String) key, contentOf(value));
            }
        });
        return out;
    }

    // A map in a record is always a record itself, so the same names are reserved in it.
    private static Object contentOf(Object value) {
        if (value instanceof Map<?, ?> map) {
            return content(map);
        }
        if (value instanceof List<?> list) {
            List<Object> out = new ArrayList<>();
            list.forEach(e -> out.add(contentOf(e)));
            return out;
        }
        return value;
    }

    /** Whether two JSON-shaped values are equal: maps by key, lists by position, numbers as doubles. */
    private static boolean same(Object a, Object b) {
        if (a instanceof Map<?, ?> x && b instanceof Map<?, ?> y) {
            return x.keySet().equals(y.keySet()) && x.keySet().stream().allMatch(k -> same(x.get(k), y.get(k)));
        }
        if (a instanceof List<?> x && b instanceof List<?> y) {
            if (x.size() != y.size()) {
                return false;
            }
            for (int i = 0; i < x.size(); i++) {
                if (!same(x.get(i), y.get(i))) {
                    return false;
                }
            }
            return true;
        }
        if (a instanceof Number x && b instanceof Number y) {
            return x.doubleValue() == y.doubleValue();
        }
        return Objects.equals(a, b);
    }
}
