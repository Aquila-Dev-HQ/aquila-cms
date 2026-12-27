package dev.aquilacms.cms.service;

import java.util.Map;

/** Entry data failed validation. {@code errors} maps field key to message, with every problem at once. */
public class CmsValidationException extends RuntimeException {

    private final Map<String, String> errors;

    public CmsValidationException(Map<String, String> errors) {
        super("Validation failed: " + errors);
        this.errors = Map.copyOf(errors);
    }

    public Map<String, String> getErrors() {
        return errors;
    }
}
