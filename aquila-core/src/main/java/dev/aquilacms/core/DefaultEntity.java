package dev.aquilacms.core;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a module's concrete entity as "use me unless the site supplies its own subclass of the same
 * base". If another concrete entity extends the default's base class, the default is left out of JPA
 * entirely and the replacement becomes the active class.
 *
 * <p>The rule is explicit and checked at startup: which class is used never depends on the order of
 * the jars on the classpath.
 *
 * <p>A valid default is a concrete {@code @Entity} whose direct superclass is an abstract
 * {@code @MappedSuperclass} (the "base").
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface DefaultEntity {
}
