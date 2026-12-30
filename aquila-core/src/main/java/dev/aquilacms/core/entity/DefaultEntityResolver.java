package dev.aquilacms.core.entity;

import dev.aquilacms.core.AquilaStartupException;
import dev.aquilacms.core.DefaultEntity;
import jakarta.persistence.Entity;
import jakarta.persistence.MappedSuperclass;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Decides, from plain class hierarchies, which {@link DefaultEntity} classes stay and which are
 * replaced. No Spring or JPA runs here, so the rules are unit-testable and the same code serves the
 * startup filter and (later) the entity registry.
 */
public final class DefaultEntityResolver {

    /**
     * The decision: which classes Hibernate must not be given, and which class is active for each base.
     *
     * @param excluded     defaults that a site entity replaced; Hibernate must never see them
     * @param activeByBase each default's direct superclass mapped to the class that wins (the default
     *                     itself when kept, the replacement otherwise)
     * @param unkept       bases for which the application keeps no entity at all, each with the sentence that
     *                     says so. Only an application's own filter or list of classes can do that. It is
     *                     allowed, because a site may do without a module's entities; whatever still points at
     *                     such a base stops the startup with that sentence
     */
    public record Resolution(Set<Class<?>> excluded, Map<Class<?>, Class<?>> activeByBase,
            Map<Class<?>, String> unkept) {

        /** Aquila's own rules always leave one entity for each base. */
        public Resolution(Set<Class<?>> excluded, Map<Class<?>, Class<?>> activeByBase) {
            this(excluded, activeByBase, Map.of());
        }

        /**
         * The sentence for {@code target} if it is a base without an entity, or an entity under one (which the
         * application left out too); else null.
         */
        public String whyUnkept(Class<?> target) {
            String reason = unkept.get(target);
            return reason != null || !excluded.contains(target) ? reason : unkept.get(target.getSuperclass());
        }
    }

    private DefaultEntityResolver() {
    }

    /**
     * Applies Aquila's rules to a set of classes: a default with no other concrete entity directly under its base
     * stays active, and one with exactly one such entity is replaced by it. Mapped superclasses and embeddables
     * among the classes never count as replacements.
     *
     * @throws AquilaStartupException for a badly declared default, two defaults sharing one base, or several
     *     entities replacing one default
     */
    public static Resolution resolve(Collection<Class<?>> entityClasses) {
        Set<Class<?>> excluded = new LinkedHashSet<>();
        Map<Class<?>, Class<?>> activeByBase = new LinkedHashMap<>();
        Map<Class<?>, Class<?>> defaultByBase = new LinkedHashMap<>();

        for (Class<?> c : entityClasses) {
            if (c.isAnnotationPresent(DefaultEntity.class)) {
                validate(c);
                Class<?> other = defaultByBase.put(c.getSuperclass(), c);
                if (other != null) {
                    throw new AquilaStartupException("Two @DefaultEntity classes share the base "
                            + c.getSuperclass().getName() + ": " + other.getName() + " and " + c.getName());
                }
            }
        }

        defaultByBase.forEach((base, def) -> {
            // A replacement is another concrete @Entity directly under the same base. The scanner's
            // result also holds @MappedSuperclass and @Embeddable classes, which must not count.
            List<Class<?>> replacements = new ArrayList<>();
            for (Class<?> c : entityClasses) {
                if (c != def && c.getSuperclass() == base && !c.isAnnotationPresent(DefaultEntity.class)
                        && c.isAnnotationPresent(Entity.class) && !Modifier.isAbstract(c.getModifiers())) {
                    replacements.add(c);
                }
            }
            if (replacements.size() > 1) {
                throw new AquilaStartupException("Entities " + names(replacements)
                        + " replace the same default " + def.getName() + ": only one may extend "
                        + base.getName());
            }
            if (replacements.isEmpty()) {
                activeByBase.put(base, def);
            } else {
                excluded.add(def);
                activeByBase.put(base, replacements.get(0));
            }
        });
        return new Resolution(excluded, activeByBase);
    }

    /** Whether a class is a {@code @DefaultEntity} declared as the rules require. */
    static boolean isValidDefault(Class<?> c) {
        Class<?> base = c.getSuperclass();
        return c.isAnnotationPresent(DefaultEntity.class)
                && c.isAnnotationPresent(Entity.class)
                && !Modifier.isAbstract(c.getModifiers())
                && base != null
                && base.isAnnotationPresent(MappedSuperclass.class)
                && Modifier.isAbstract(base.getModifiers());
    }

    /** Stops the startup for a {@code @DefaultEntity} that is not declared as the rules require. */
    private static void validate(Class<?> c) {
        if (!isValidDefault(c)) {
            throw new AquilaStartupException("@DefaultEntity " + c.getName()
                    + " must be a concrete @Entity whose direct superclass is an abstract @MappedSuperclass");
        }
    }

    /** The class names as a bracketed list, for an error message. */
    private static String names(List<Class<?>> classes) {
        return classes.stream().map(Class::getName).toList().toString();
    }
}
