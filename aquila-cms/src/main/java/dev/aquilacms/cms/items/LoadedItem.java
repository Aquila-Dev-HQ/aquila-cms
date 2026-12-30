package dev.aquilacms.cms.items;

import dev.aquilacms.cms.types.CmsTypeDescriptor;
import dev.aquilacms.core.ExtensionInfo;
import dev.aquilacms.core.Model;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * One content item as the CMS handles it: the entity plus its {@code @Extends} rows, which are loaded or
 * created together and saved in one transaction.
 */
public final class LoadedItem {

    private final CmsTypeDescriptor type;
    private final Model entity;
    private final Map<Class<? extends Model>, Model> extensions;

    public LoadedItem(CmsTypeDescriptor type, Model entity, Map<Class<? extends Model>, Model> extensions) {
        this.type = type;
        this.entity = entity;
        // Copied, because extensionOrCreate adds to it.
        this.extensions = new LinkedHashMap<>(extensions);
    }

    public CmsTypeDescriptor type() {
        return type;
    }

    public Model entity() {
        return entity;
    }

    /** The item's row of that extension class; empty when it has none (an extension row is only made when needed). */
    public Optional<Model> extension(Class<? extends Model> extensionClass) {
        return Optional.ofNullable(extensions.get(extensionClass));
    }

    /**
     * The extension row for this item, creating an unsaved one when there is none yet. Its {@code @MapsId} field is
     * set to the entity, which is how JPA learns the row shares the entity's id (Hibernate copies the id on persist).
     * The fields are private and the class may have a non-public constructor, hence {@code setAccessible}.
     */
    public Model extensionOrCreate(ExtensionInfo info) {
        Model existing = extensions.get(info.extensionClass());
        if (existing != null) {
            return existing;
        }
        try {
            Constructor<? extends Model> constructor = info.extensionClass().getDeclaredConstructor();
            constructor.setAccessible(true);
            Model created = constructor.newInstance();
            Field target = info.targetField();
            target.setAccessible(true);
            target.set(created, entity);
            extensions.put(info.extensionClass(), created);
            return created;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot create extension " + info.extensionClass().getName()
                    + "; it needs a no-argument constructor", e);
        }
    }

    /** The extension rows the item has, including any made by {@link #extensionOrCreate} that are not saved yet. */
    public Collection<Model> extensions() {
        return extensions.values();
    }
}
