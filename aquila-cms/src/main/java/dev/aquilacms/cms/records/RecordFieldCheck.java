package dev.aquilacms.cms.records;

import dev.aquilacms.cms.content.CmsField;
import dev.aquilacms.cms.content.CmsRecords;
import dev.aquilacms.cms.types.CmsTypeScanner;
import dev.aquilacms.core.AquilaStartupException;
import java.lang.reflect.Field;
import java.util.Collection;

/**
 * The mistakes in an entity's list of records that must be found before Hibernate starts. All others are found
 * afterwards by {@link RecordScanner}; these two would make Hibernate stop first, and its message would mislead or bury
 * ours:
 * <ul>
 *   <li>{@link CmsRecords} forgotten: Hibernate advises {@code @ElementCollection} or {@code @OneToMany}, which are
 *       other things;</li>
 *   <li>{@link CmsRecords} on something that isn't a {@code List<X>}: Hibernate only says it could not create our
 *       type.</li>
 * </ul>
 */
public final class RecordFieldCheck {

    private RecordFieldCheck() {
    }

    /**
     * Looks at the fields each of these classes declares, and stops startup with an {@link AquilaStartupException} at
     * the first of the two mistakes.
     *
     * @param classNames the classes Hibernate is about to map: entities and mapped superclasses
     */
    public static void check(Collection<String> classNames, ClassLoader loader) {
        for (String name : classNames) {
            Class<?> mapped;
            try {
                mapped = Class.forName(name, false, loader); // "false": load it without running its static code
            } catch (ClassNotFoundException | LinkageError e) {
                throw new AquilaStartupException("Cannot load entity class " + name + ": " + e);
            }
            for (Field f : mapped.getDeclaredFields()) {
                String where = name + "." + f.getName();
                if (f.isAnnotationPresent(CmsRecords.class)) {
                    RecordScanner.elementType(where, f);
                } else if (f.isAnnotationPresent(CmsField.class)) {
                    CmsTypeScanner.requireCmsRecords(where, f);
                }
            }
        }
    }
}
