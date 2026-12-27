package dev.aquilacms.core;

import java.lang.reflect.Field;

/**
 * One validated extension, as the {@link EntityRegistry} reports it.
 *
 * @param extensionClass the extension entity (the one annotated {@link Extends})
 * @param target         the entity it extends, already resolved to the <em>active</em> class (so a
 *                       base replaced by a site entity shows the site entity)
 * @param targetField    the extension's {@code @OneToOne @MapsId} field that points at the target; possibly
 *                       inherited, and its Java type may be the replaceable base rather than {@code target}
 * @param order          {@link Extends#order()}
 */
public record ExtensionInfo(Class<? extends Model> extensionClass, Class<? extends Model> target,
                            Field targetField, int order) {
}
