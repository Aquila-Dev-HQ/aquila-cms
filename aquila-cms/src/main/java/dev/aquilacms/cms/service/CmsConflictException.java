package dev.aquilacms.cms.service;

/** The request conflicts with current state (e.g. a type that still has entries). Mapped to a 409 problem. */
public class CmsConflictException extends RuntimeException {
    public CmsConflictException(String detail) {
        super(detail);
    }
}
