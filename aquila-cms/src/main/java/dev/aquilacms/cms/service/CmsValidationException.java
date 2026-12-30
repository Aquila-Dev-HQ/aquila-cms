package dev.aquilacms.cms.service;

import java.util.Map;

/**
 * Entry data failed validation. {@code errors} maps field key to message, with every problem at once. Mapped to a 400
 * problem that carries the map, by the controller advice.
 */
public class CmsValidationException extends RuntimeException {

    private final Map<String, String> errors;

    /** Keeps a copy of {@code errors} that cannot be changed; a null key or message in it is refused. */
    public CmsValidationException(Map<String, String> errors) {
        super("Validation failed: " + errors);
        this.errors = Map.copyOf(errors);
    }

    public Map<String, String> getErrors() {
        return errors;
    }
}
