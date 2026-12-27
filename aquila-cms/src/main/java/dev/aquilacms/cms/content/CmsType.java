package dev.aquilacms.cms.content;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Inherited;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a JPA entity as a content type the CMS manages (admin forms, public API). The entity must extend
 * {@code dev.aquilacms.core.Model}. At startup the CMS finds every {@code @Entity} carrying this annotation in JPA's
 * metamodel (the list of everything Hibernate mapped), so a type needs no registration anywhere else.
 *
 * <p>{@code @Inherited} means a subclass of an annotated class counts as annotated too, so a module can ship an
 * annotated base class and a site extends it.
 */
@Documented
@Inherited
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
public @interface CmsType {

    /** URL-safe, unique id used in the REST paths (for example {@code blog-post}). */
    String apiId();

    /** Whether the public read API serves this type. {@code Publishable} types are public regardless. */
    boolean publicApi() default false;

    /** Display name used only when the site's messages file has no entry for this type. */
    String name() default "";

    /** Plural display name; same fallback rule as {@link #name()}. */
    String plural() default "";

    /** Default sort for lists, empty meaning the CMS default. */
    String defaultSort() default "";
}
