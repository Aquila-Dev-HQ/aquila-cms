package dev.aquilacms.core.entity;

import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OneToOne;
import java.lang.annotation.Annotation;
import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.Optional;
import java.util.Set;

/**
 * The four JPA association annotations. Each is put on a field that holds another entity or a
 * collection of them, and its name says how many rows there may be on either side.
 *
 * <p>Each kind lists the attributes Jakarta Persistence 3.2 gives its annotation. Aquila retargets an
 * association through generated XML, so it has to know which settings it understands: one it doesn't
 * know (from a newer JPA version, say) must fail startup rather than risk being lost.
 */
public enum AssociationKind {
    MANY_TO_ONE(ManyToOne.class, "targetEntity", "cascade", "fetch", "optional"),
    ONE_TO_ONE(OneToOne.class, "targetEntity", "cascade", "fetch", "optional", "mappedBy", "orphanRemoval"),
    ONE_TO_MANY(OneToMany.class, "targetEntity", "cascade", "fetch", "mappedBy", "orphanRemoval"),
    MANY_TO_MANY(ManyToMany.class, "targetEntity", "cascade", "fetch", "mappedBy");

    private final Class<? extends Annotation> annotationType;
    private final Set<String> knownAttributes;

    AssociationKind(Class<? extends Annotation> annotationType, String... knownAttributes) {
        this.annotationType = annotationType;
        this.knownAttributes = Set.of(knownAttributes);
    }

    /** The kind of association the field declares, or empty if it is not an association. */
    public static Optional<AssociationKind> of(Field f) {
        return Arrays.stream(values()).filter(k -> f.isAnnotationPresent(k.annotationType)).findFirst();
    }

    /** This kind's annotation as written on the field, or null if the field is of another kind. */
    public Annotation annotationOn(Field f) {
        return f.getAnnotation(annotationType);
    }

    /** The names of the annotation's attributes that Aquila knows how to carry over (see the class comment). */
    public Set<String> knownAttributes() {
        return knownAttributes;
    }
}
