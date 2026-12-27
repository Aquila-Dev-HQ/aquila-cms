package dev.aquilacms.cms.content;

import org.springframework.data.jpa.domain.Specification;

/**
 * Capability marker: deleting an item moves it to the trash (sets {@code deletedAt}) instead of removing the row.
 * The entity declares {@code @Embedded private SoftDeletion softDeletion = new SoftDeletion();}.
 */
public interface SoftDeletable {

    SoftDeletion getSoftDeletion();

    default boolean isTrashed() {
        // Hibernate leaves an embedded object null when all its columns are null, whatever the field initialiser says.
        SoftDeletion d = getSoftDeletion();
        return d != null && d.getDeletedAt() != null;
    }

    /**
     * A Spring Data {@link Specification} (a reusable WHERE clause) that keeps only items outside the trash, for a
     * site's own repositories: {@code repository.findAll(SoftDeletable.notTrashed())}.
     */
    static <T> Specification<T> notTrashed() {
        return (root, query, builder) -> builder.isNull(root.get("softDeletion").get("deletedAt"));
    }
}
