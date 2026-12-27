package dev.aquilacms.cms.items.values;

/** Who is reading: the admin sees everything, the public API must not leak unpublished or trashed linked items. */
public enum ReadMode {
    ADMIN,
    PUBLIC
}
