package dev.aquilacms.cms.content;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Put on an abstract class (or interface): a {@link CmsRecords} list of this type is a <em>mixed</em> list, which may
 * hold a record of any of its concrete subclasses.
 *
 * <pre>{@code
 * @CmsRecordBase(suffix = "Section")
 * public abstract class Section extends RecordModel { ... }
 *
 * public class TextSection extends Section { ... }     // stored as "text"
 * public class GallerySection extends Section { ... }  // stored as "gallery"
 * }</pre>
 *
 * Subclasses in the application's own packages are found by themselves, like Spring finds a {@code @Component}; those
 * elsewhere are listed in a {@link CmsRecordClasses} bean. The short name is stored with each record, so that the CMS
 * knows which class to make of it. It comes from the class name (see {@link CmsRecord} to choose one).
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
public @interface CmsRecordBase {

    /** Left off the end of each subclass's name when its record type name is made. */
    String suffix() default "";
}
