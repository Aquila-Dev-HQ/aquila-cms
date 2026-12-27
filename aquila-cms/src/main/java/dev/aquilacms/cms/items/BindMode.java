package dev.aquilacms.cms.items;

/**
 * How strictly {@link ItemBinder#apply} treats a form. STRICT is a user's save: every problem is reported. LENIENT is
 * for replaying data stored earlier (a pending revision written before the entity's code changed): unknown keys and
 * values that no longer fit are skipped. STRICT_EXCEPT_OPTIONS is for taking an item offline: STRICT, but a value that
 * is no longer one of its field's {@code @CmsField(options = ...)} is kept, not refused.
 */
public enum BindMode {
    STRICT,
    STRICT_EXCEPT_OPTIONS,
    LENIENT
}
