package dev.aquilacms.cms.items.values;

/**
 * A request value that can't become the entity value. The message is shown next to the form field (the admin's
 * {@code errors} map).
 */
public class FieldValueException extends RuntimeException {

    public FieldValueException(String message) {
        super(message);
    }
}
