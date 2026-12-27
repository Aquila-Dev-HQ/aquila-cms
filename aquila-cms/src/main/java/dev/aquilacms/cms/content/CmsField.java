package dev.aquilacms.cms.content;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Exposes an entity field to the CMS (a form input, a column, a public API property). A field without this
 * annotation is invisible to the CMS: it is in no form and no list, and never in the public API. Validation rules
 * come from ordinary Bean Validation annotations on the same field ({@code @NotBlank}, {@code @Size}), not from
 * here.
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.FIELD)
public @interface CmsField {

    /** Form label used only when the messages file has no entry for the field. */
    String label() default "";

    /** Help text with the same fallback rule as {@link #label()}. */
    String help() default "";

    /** Marks the title field; each type has exactly one, and it must be a {@code String}. */
    boolean title() default false;

    /** Show as a column in the admin list. */
    boolean listed() default false;

    /** Include in the admin list's text search ({@code String} fields only). */
    boolean searchable() default false;

    /** Allow filtering on it in lists and the public API (enum, options, boolean and link fields). */
    boolean filterable() default false;

    /** Position in the form and list; the default means declaration order. */
    int order() default Integer.MAX_VALUE;

    /** Overrides the type inferred from the Java type where that is ambiguous (for a {@code String}). */
    CmsFieldType type() default CmsFieldType.INFER;

    /**
     * Makes a {@code String} field a select whose choices come from this bean (see {@link CmsOptions}), for when an
     * enum won't do. The default, the interface itself, means none (an annotation attribute can't be null).
     */
    Class<? extends CmsOptions> options() default CmsOptions.class;
}
