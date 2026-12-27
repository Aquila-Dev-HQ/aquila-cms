package dev.aquilacms.cms.content;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Fixes a record class's type name, the {@code _type} its stored records carry. Without it the name follows the class
 * name ({@code TextSection} becomes {@code text} under a {@link CmsRecordBase} with the suffix {@code Section}), so
 * renaming the class would leave its stored records without a class. With it the name stays the same, whatever the
 * class is called.
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
public @interface CmsRecord {

    /** Unique among all the site's record classes. */
    String name();
}
