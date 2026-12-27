package dev.aquilacms.core;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks an entity as an <em>extension</em> of another entity: a small side table that adds fields to
 * the target without changing or subclassing it. The extension shares the target's id, which in JPA
 * is spelled {@code @OneToOne @MapsId} on a field of the target's type.
 *
 * <p>{@code @MapsId} makes the extension's primary key the target's key as well, so a target has at
 * most one row in the side table (one row of SEO fields per page, for example).
 *
 * <p>The {@link EntityRegistry} checks the rules at startup; see {@link EntityRegistry}.
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
public @interface Extends {

    /**
     * The entity being extended: a concrete entity, or the abstract base of a {@link DefaultEntity}
     * (the extension then applies to whichever class is active for that base).
     */
    Class<? extends Model> value();

    /** Sort position among several extensions of one target: lower first, then by class name. */
    int order() default 0;
}
