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

    @Column(name = "slug", length = 100)
    private String slug;

    // EnumType.STRING stores "DRAFT"/"PUBLISHED", not 0/1, so reordering the enum never corrupts data.
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 16)
    private PublicationStatus status = PublicationStatus.DRAFT;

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

    public boolean isPublished() {
        return status == PublicationStatus.PUBLISHED;
    }
}
