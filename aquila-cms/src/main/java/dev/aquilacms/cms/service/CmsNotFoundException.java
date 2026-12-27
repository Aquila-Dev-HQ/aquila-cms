package dev.aquilacms.cms.service;

/** A requested type, entry or media item does not exist. Mapped to a 404 problem by the controller advice. */
public class CmsNotFoundException extends RuntimeException {
    public CmsNotFoundException(String detail) {
        super(detail);
    }
}
