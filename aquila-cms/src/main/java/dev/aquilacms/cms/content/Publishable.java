package dev.aquilacms.cms.content;

/**
 * Capability marker: items of this entity have a draft/published life cycle, a slug and a published date.
 * The CMS checks {@code instanceof Publishable}. An interface cannot hold fields and Java allows one superclass, so
 * the columns live in the {@link Publication} embeddable and the entity exposes it here. The entity declares
 * {@code @Embedded private Publication publication = new Publication();}.
 */
public interface Publishable {

    /** The embedded {@link Publication} that holds this item's slug, status and published date. */
    Publication getPublication();
}
