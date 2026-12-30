package dev.aquilacms.core.entity;

import dev.aquilacms.core.AquilaStartupException;
import jakarta.persistence.Embeddable;
import jakarta.persistence.Entity;
import jakarta.persistence.MappedSuperclass;
import java.lang.annotation.Annotation;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.lang.reflect.TypeVariable;
import java.lang.reflect.WildcardType;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

/**
 * Lists the associations typed with a replaceable base (the abstract {@code @MappedSuperclass} above a
 * {@code @DefaultEntity}), each with the class it must really point at.
 *
 * <p>Why this is needed: Hibernate can't map a relation to a {@code @MappedSuperclass}, which has no
 * table. And the class can't be chosen later, when the relation is used, because JPA reads the field's
 * declared type once, at startup. So Aquila has to work out the real target before Hibernate starts.
 *
 * <p>Plain reflection, no Spring or Hibernate, so the rules are unit-testable. Anything that looks like
 * it needs retargeting but can't be done fails startup here, with a clearer message than Hibernate's.
 */
public final class AssociationPlanner {

    private AssociationPlanner() {
    }

    /**
     * The associations that must be retargeted, found by reading the fields of the classes Hibernate will map.
     * Throws {@link AquilaStartupException} for one that points at a replaceable base but can't be retargeted, or
     * at a class Hibernate could not point at (a replaced default, say).
     *
     * @param candidates the scanned entities, mapped superclasses and embeddables
     * @param resolution which defaults are replaced and which class is active per base
     * @return ordered by declaring class name, then field name
     */
    static List<AssociationRetarget> plan(Collection<Class<?>> candidates,
            DefaultEntityResolver.Resolution resolution) {
        return plan(candidates, resolution, AssociationKind::knownAttributes);
    }

    /** As above; {@code known} lets a test stand in for an attribute a later JPA version might add. */
    static List<AssociationRetarget> plan(Collection<Class<?>> candidates,
            DefaultEntityResolver.Resolution resolution, Function<AssociationKind, Set<String>> known) {
        List<AssociationRetarget> retargets = new ArrayList<>();
        for (Class<?> c : classesToRead(candidates, resolution)) {
            for (Field field : c.getDeclaredFields()) {
                AssociationKind.of(field).ifPresent(
                        kind -> check(c, field, kind, resolution, known).ifPresent(retargets::add));
            }
        }
        retargets.sort(Comparator.<AssociationRetarget, String>comparing(r -> r.declaringClass().getName())
                .thenComparing(r -> r.field().getName()));
        return retargets;
    }

    /**
     * The classes whose fields Hibernate will actually map: entities that weren't replaced, the mapped
     * superclasses above them (their fields become columns of those entities' tables), and embeddables.
     *
     * <p>A mapped superclass counts even when it lies outside the scanned packages, in a shared library say.
     * Hibernate finds it by walking up from the entity, so its base-typed fields need retargeting like any other.
     */
    private static Set<Class<?>> classesToRead(Collection<Class<?>> candidates,
            DefaultEntityResolver.Resolution resolution) {
        Set<Class<?>> classes = new LinkedHashSet<>();
        for (Class<?> c : candidates) {
            if (c.isAnnotationPresent(Embeddable.class)) {
                classes.add(c);
            } else if (c.isAnnotationPresent(Entity.class) && !resolution.excluded().contains(c)) {
                classes.add(c);
                for (Class<?> s = c.getSuperclass(); s != null; s = s.getSuperclass()) {
                    if (s.isAnnotationPresent(MappedSuperclass.class)) {
                        classes.add(s);
                    }
                }
            }
        }
        return classes;
    }

    /** Checks one association field; the result is present if it has to be retargeted. */
    private static Optional<AssociationRetarget> check(Class<?> declaring, Field field, AssociationKind kind,
            DefaultEntityResolver.Resolution resolution, Function<AssociationKind, Set<String>> known) {
        String name = declaring.getName() + "." + field.getName();
        // A base the application keeps no entity for is still a base: what points at it gets that answer below.
        Set<Class<?>> bases = new LinkedHashSet<>(resolution.activeByBase().keySet());
        bases.addAll(resolution.unkept().keySet());

        Class<?> explicit = explicitTarget(kind.annotationOn(field));
        if (explicit != void.class) {
            // The developer chose the class, so it is left alone, unless Hibernate could never point at it.
            checkUsable(name + " names ", explicit, declaring, resolution);
            if (bases.contains(explicit)) {
                // The base is the one class Aquila can't make work here. Hibernate keeps a targetEntity exactly
                // as written, even over the generated orm.xml (tried with 7.4.15), so the field would still point
                // at a class without a table. Hibernate's own "not an '@Entity' type" doesn't say what to do.
                throw new AquilaStartupException(name + " names " + explicit.getName() + " in targetEntity. Aquila "
                        + "points a field typed with a replaceable base at the active class, but can't change a "
                        + "targetEntity. Remove the targetEntity and type the field with " + explicit.getName());
            }
            return Optional.empty();
        }

        if (Map.class.isAssignableFrom(field.getType())) {
            if (bases.contains(upperBound(typeArgument(field, 1)))) {
                throw new AquilaStartupException(name + ": Map-valued associations to a replaceable base are "
                        + "not supported yet; use a List or Set instead");
            }
            return Optional.empty();
        }

        if (Collection.class.isAssignableFrom(field.getType())) {
            Type element = typeArgument(field, 0);
            boolean unreadable = element == null || element instanceof WildcardType
                    || element instanceof TypeVariable<?>;
            // Elsewhere an unreadable element is a plain Hibernate mistake, which Hibernate reports itself.
            if (unreadable && (bases.contains(upperBound(element))
                    || (!declaring.isAnnotationPresent(Embeddable.class) && holdsBaseTypedField(declaring, bases)))) {
                throw new AquilaStartupException(name + ": Aquila can't read the collection's element type; "
                        + "use a concrete element type (such as List<Page>) or set targetEntity");
            }
        }

        Class<?> type = targetType(field).orElse(null);
        if (type == null) {
            return Optional.empty();
        }
        checkUsable(name + " is typed with ", type, declaring, resolution);
        if (!bases.contains(type)) {
            return Optional.empty();
        }
        if (declaring.isAnnotationPresent(Embeddable.class)) {
            throw new AquilaStartupException(name + ": associations to a replaceable base inside an @Embeddable "
                    + "are not supported yet; move the association to the entity");
        }
        checkAttributes(name, kind.annotationOn(field), known.apply(kind));
        return Optional.of(new AssociationRetarget(declaring, field, kind, resolution.activeByBase().get(type)));
    }

    /**
     * Refuses the targets that Hibernate can't point at, whether the field's type or {@code targetEntity} names
     * them. Hibernate would refuse them too, but only by saying the class is not an entity: for a replaced default,
     * which does carry {@code @Entity}, that is baffling. So say what replaced it, or that the application's own
     * filter or list left nothing to point at.
     *
     * @param subject   how the message starts: the field, and how it refers to {@code target}
     * @param declaring the class holding the field. An {@code @Embeddable} can't hold an association to a base yet,
     *                  so there the advice names only the replacement
     */
    private static void checkUsable(String subject, Class<?> target, Class<?> declaring,
            DefaultEntityResolver.Resolution resolution) {
        String whyUnkept = resolution.whyUnkept(target);
        if (whyUnkept != null) {
            throw new AquilaStartupException(subject + target.getName() + ". " + whyUnkept);
        }
        if (resolution.excluded().contains(target)) {
            Class<?> base = target.getSuperclass();
            String advice = declaring.isAnnotationPresent(Embeddable.class)
                    ? ". Use the replacement instead (an @Embeddable can't hold an association to the base yet)"
                    : ". Use the base " + base.getName() + " or the replacement instead";
            throw new AquilaStartupException(subject + target.getName() + ", which has been replaced by "
                    + resolution.activeByBase().get(base).getName() + advice);
        }
        if (!resolution.activeByBase().containsKey(target)
                && target.isAnnotationPresent(MappedSuperclass.class) && Modifier.isAbstract(target.getModifiers())) {
            throw new AquilaStartupException(subject + target.getName() + ", an abstract @MappedSuperclass; it must "
                    + "be typed with an entity, or with the base of a @DefaultEntity");
        }
    }

    /**
     * The class the field's type says it points at: the element type for a collection, else the field's type.
     * Empty when the declaration doesn't name one. That includes a generic {@code T owner} on a mapped
     * superclass, where each subclass binds {@code T} and Hibernate follows that binding.
     */
    private static Optional<Class<?>> targetType(Field field) {
        if (Map.class.isAssignableFrom(field.getType())) {
            return Optional.empty();
        }
        if (Collection.class.isAssignableFrom(field.getType())) {
            Type element = typeArgument(field, 0);
            return element instanceof Class<?> || element instanceof ParameterizedType
                    ? Optional.of(upperBound(element))
                    : Optional.empty();
        }
        return field.getGenericType() instanceof TypeVariable<?> ? Optional.empty() : Optional.of(field.getType());
    }

    /**
     * Whether the class itself declares an association typed with a replaceable base and without a
     * {@code targetEntity}. A collection whose element type can't be read is refused when it sits next to one,
     * on an entity or mapped superclass.
     */
    private static boolean holdsBaseTypedField(Class<?> c, Set<Class<?>> bases) {
        return Arrays.stream(c.getDeclaredFields()).anyMatch(f -> AssociationKind.of(f)
                .filter(kind -> explicitTarget(kind.annotationOn(f)) == void.class)
                .flatMap(kind -> targetType(f))
                .filter(bases::contains)
                .isPresent());
    }

    /** The {@code i}th generic argument of the field's declared type ({@code List<Page>}), or null if raw. */
    private static Type typeArgument(Field field, int i) {
        return field.getGenericType() instanceof ParameterizedType p && p.getActualTypeArguments().length > i
                ? p.getActualTypeArguments()[i]
                : null;
    }

    /** The class a type is known to be at least: {@code ? extends Page} and {@code T extends Page} give Page. */
    private static Class<?> upperBound(Type type) {
        return switch (type) {
            case Class<?> c -> c;
            case ParameterizedType p -> upperBound(p.getRawType());
            case WildcardType w -> upperBound(w.getUpperBounds()[0]);
            case TypeVariable<?> v -> upperBound(v.getBounds()[0]);
            case null, default -> Object.class;
        };
    }

    /** The annotation's {@code targetEntity}; {@code void.class}, its default, when the developer set none. */
    private static Class<?> explicitTarget(Annotation association) {
        return (Class<?>) value(association, "targetEntity");
    }

    /**
     * Stops the startup if the annotation sets an attribute that is not in {@code known} to something other than
     * its default: the generated XML would not carry it over.
     */
    private static void checkAttributes(String name, Annotation association, Set<String> known) {
        for (Method attribute : association.annotationType().getDeclaredMethods()) {
            // deepEquals because `cascade` is an array, which equals() would compare by identity.
            if (!known.contains(attribute.getName())
                    && !Objects.deepEquals(value(association, attribute.getName()), attribute.getDefaultValue())) {
                throw new AquilaStartupException(name + " sets @" + association.annotationType().getSimpleName()
                        + "(" + attribute.getName() + "), which Aquila doesn't know how to keep when it retargets "
                        + "the field; remove it, or type the field with a concrete entity");
            }
        }
    }

    /** Reads an annotation attribute by name; an annotation's attributes are methods on its interface. */
    private static Object value(Annotation annotation, String attribute) {
        try {
            return annotation.annotationType().getMethod(attribute).invoke(annotation);
        } catch (NoSuchMethodException | IllegalAccessException | InvocationTargetException e) {
            throw new IllegalStateException("Cannot read " + attribute + " of " + annotation, e);
        }
    }
}
