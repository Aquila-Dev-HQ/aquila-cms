package dev.aquilacms.cms.content;

/** Where a {@link Publishable} item stands: only {@code PUBLISHED} items are served by the public API. */
public enum PublicationStatus {
    DRAFT,
    PUBLISHED
}
