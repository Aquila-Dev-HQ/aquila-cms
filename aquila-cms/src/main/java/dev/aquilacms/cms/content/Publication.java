package dev.aquilacms.cms.content;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import java.time.Instant;

/**
 * The columns a {@link Publishable} entity needs, held in one embedded object.
 *
 * <p>{@code @Embeddable} is JPA's value object: no table or id of its own, its fields become columns of the owning
 * entity's table (the entity declares it with {@code @Embedded}). So any entity can have these columns (slug, status,
 * published_at) without a superclass for them.
 */
@Embeddable
public class Publication {

    // The item's name in URLs, unique within its type. Made from the title when the editor gives none (see Slugs).
    @Column(name = "slug", length = 100)
    private String slug;

    // EnumType.STRING stores "DRAFT"/"PUBLISHED", not 0/1, so reordering the enum never corrupts data.
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 16)
    private PublicationStatus status = PublicationStatus.DRAFT;

    // Set the first time the item is published; the CMS does not change it after that, so republishing keeps the date.
    @Column(name = "published_at")
    private Instant publishedAt;

    public String getSlug() {
        return slug;
    }

    public void setSlug(String slug) {
        this.slug = slug;
    }

    public PublicationStatus getStatus() {
        return status;
    }

    public void setStatus(PublicationStatus status) {
        this.status = status;
    }

    public Instant getPublishedAt() {
        return publishedAt;
    }

    public void setPublishedAt(Instant publishedAt) {
        this.publishedAt = publishedAt;
    }

    /** Whether the item is live rather than a draft. */
    public boolean isPublished() {
        return status == PublicationStatus.PUBLISHED;
    }
}
