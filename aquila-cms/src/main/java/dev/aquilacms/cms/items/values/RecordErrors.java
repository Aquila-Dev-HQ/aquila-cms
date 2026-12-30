package dev.aquilacms.cms.items.values;

import jakarta.validation.ConstraintViolation;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Everything that is wrong inside one list of records. A plain {@link FieldValueException} has one message for its
 * field; this one has a message per place, keyed by the path below the field: {@code [1].url},
 * {@code [0].links[2].label}, or the empty string for the list itself. The number is the position in the list as it
 * was sent.
 */
public class RecordErrors extends FieldValueException {

    // Message by path, in the order the problems were found.
    private final Map<String, String> errors;

    /**
     * The exception's own message is the first of them.
     *
     * @param errors at least one
     */
    public RecordErrors(Map<String, String> errors) {
        super(errors.values().iterator().next());
        this.errors = Collections.unmodifiableMap(new LinkedHashMap<>(errors));
    }

    /** An error about the value itself. */
    public RecordErrors(String message) {
        this(Map.of("", message));
    }

    /** The messages by path, in the order they were found. Unmodifiable. */
    public Map<String, String> errors() {
        return errors;
    }

    /** The messages of any converter's exception by path; one of a simple field is about the value itself. */
    public static Map<String, String> of(FieldValueException e) {
        return e instanceof RecordErrors records ? records.errors() : Map.of("", e.getMessage());
    }

    /**
     * Whether a Bean Validation error is about a field whose value was already refused. That value was never set, so
     * the validator judged the old or empty one, and "must not be empty" about a list that was sent would mislead.
     */
    public static boolean isAbout(ConstraintViolation<?> v, Set<String> refusedFields) {
        // Null for a rule on the class, which is about no field; an immutable Set refuses even to be asked for null.
        String field = v.getPropertyPath().iterator().next().getName();
        return field != null && refusedFields.contains(field);
    }
}
