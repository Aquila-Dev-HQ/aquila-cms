package dev.aquilacms.cms.content;

/**
 * A media asset chosen in a record: its id, and nothing else. A record is data inside a column, so it can't hold a
 * {@code @ManyToOne MediaAsset} as an entity can; code that needs the asset loads it by this id. Use
 * {@code List<MediaRef>} for several, in order.
 */
public record MediaRef(long id) {
}
