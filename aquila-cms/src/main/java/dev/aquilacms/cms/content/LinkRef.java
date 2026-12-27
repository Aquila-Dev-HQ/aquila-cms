package dev.aquilacms.cms.content;

/**
 * A link from a record to another item: its id. The {@code T} says which content type may be chosen;
 * it is read from the field's declaration, so always write it ({@code LinkRef<Author>}). Code that needs the item
 * loads it by this id. Use {@code List<LinkRef<T>>} for several.
 *
 * @param <T> a {@link CmsType} entity class, or a replaceable base of one
 */
public record LinkRef<T>(long id) {
}
