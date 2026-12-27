package dev.aquilacms.cms.items.values;

/**
 * A pointer from one item to another item or media file, in the shape the {@code cms_reference} table stores:
 * the target's {@code @CmsType} apiId (or {@link #MEDIA}) and its id.
 */
public record TargetRef(String targetType, long targetId) {

    /** The reserved {@code targetType} for a media library file. */
    public static final String MEDIA = "cms-media";
}
