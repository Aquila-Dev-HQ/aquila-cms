package dev.aquilacms.core;

/** Thrown by every Aquila startup check, so a misconfigured app fails fast with one recognisable exception type. */
public class AquilaStartupException extends IllegalStateException {

    public AquilaStartupException(String message) {
        super(message);
    }
}
