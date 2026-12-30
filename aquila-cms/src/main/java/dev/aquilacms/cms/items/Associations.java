package dev.aquilacms.cms.items;

import jakarta.persistence.EntityManager;
import jakarta.persistence.FlushModeType;
import jakarta.persistence.OneToOne;
import jakarta.persistence.PersistenceUnitUtil;
import jakarta.persistence.metamodel.Attribute;
import jakarta.persistence.metamodel.EntityType;
import jakarta.persistence.metamodel.PluralAttribute;
import jakarta.persistence.metamodel.SingularAttribute;
import java.lang.reflect.AnnotatedElement;
import java.lang.reflect.Field;
import java.util.List;
import java.util.Objects;
import org.hibernate.Hibernate;
import org.springframework.beans.PropertyAccessorFactory;

/**
 * What the delete path needs to know about JPA relations, read from Hibernate's metamodel (its runtime list of every
 * mapped entity and attribute; see {@link ReferenceFinder}). Shared by {@link ReferenceFinder}, which asks "what
 * blocks this delete?", and {@link ItemService#delete}, which tidies up the in-memory side of two-way one-to-ones, so
 * both read a relation the same way.
 */
final class Associations {

    private Associations() {}

    /** The class at the other end of a relation attribute (the element type for a collection), or null for neither. */
    static Class<?> otherEnd(Attribute<?, ?> attr) {
        if (attr instanceof PluralAttribute<?, ?, ?> p) {
            return p.getElementType().getJavaType();
        }
        if (attr instanceof SingularAttribute<?, ?> s) {
            return s.getJavaType();
        }
        return null;
    }

    /** Either direction: a field typed with a replaceable base class also points at its replacement, and back. */
    static boolean related(Class<?> a, Class<?> b) {
        return a != null && b != null && (a.isAssignableFrom(b) || b.isAssignableFrom(a));
    }

    /**
     * {@code @OneToOne(mappedBy = ...)}, read from the field (or getter) the metamodel attribute was mapped from: the
     * inverse side of the relation. It holds no column; the other entity's row holds the key.
     */
    static boolean isInverseOneToOne(Attribute<?, ?> attr) {
        if (attr.getPersistentAttributeType() != Attribute.PersistentAttributeType.ONE_TO_ONE
                || !(attr.getJavaMember() instanceof AnnotatedElement member)) {
            return false;
        }
        OneToOne o = member.getAnnotation(OneToOne.class);
        return o != null && !o.mappedBy().isEmpty();
    }

    /** The metamodel lists an inherited attribute again under every subclass; the superclass already covers it. */
    static boolean inherited(EntityType<?> source, Attribute<?, ?> attr) {
        return source.getSupertype() instanceof EntityType<?> parent
                && parent.getAttributes().stream().anyMatch(a -> a.getName().equals(attr.getName()));
    }

    /**
     * Before {@code em.remove(removed)}: sets to null every inverse {@code @OneToOne} that a <em>managed</em> entity
     * holds pointing at {@code removed}.
     *
     * <p>Why: JPA expects the code to keep both sides of a two-way relation in step; it never updates the other side
     * for you. An EAGER one-to-one (JPA's default) loads the other entity together with the item, and that entity's
     * inverse field points back at it. Once the item is removed, Hibernate's flush finds a managed entity still
     * pointing at a deleted one and refuses ({@code TransientPropertyValueException}). Hibernate checks every managed
     * entity at flush, so the CMS clears the pointer first, as the site's own code would.
     *
     * <p>Only in-memory copies change: the inverse side holds no column, so clearing it writes no SQL and deletes
     * nothing (the CMS never deletes more than the editor chose). The other row stays; its key column,
     * on the removed item's own row, goes with that row. What does run is one SELECT per inverse attribute that
     * targets the item's class.
     *
     * <p>The query asks for the entities themselves ({@code select e ... where e.<attr> = :item}), never for an id
     * attribute: the other entity may name its identifier anything (or have an ordinary column called {@code id}),
     * and comparing with the item as an entity parameter lets Hibernate use whatever the mapping says. A managed
     * instance comes back as itself (Hibernate keeps one object per row per transaction); a row that isn't in memory
     * yet is loaded. There is at most one such row per relation, because the key is on the item's own row and names
     * exactly one other row.
     */
    static void clearInverseOneToOnes(EntityManager em, Object removed) {
        PersistenceUnitUtil util = em.getEntityManagerFactory().getPersistenceUnitUtil();
        Class<?> removedClass = Hibernate.getClass(removed);
        Object removedId = util.getIdentifier(removed);
        for (EntityType<?> source : em.getMetamodel().getEntities()) {
            for (Attribute<?, ?> attr : source.getAttributes()) {
                // Only attributes whose declared type the item is an instance of can point at it (a field typed
                // with a replaceable base points at its replacement too); others couldn't even bind :item.
                Class<?> other = otherEnd(attr);
                if (!isInverseOneToOne(attr) || other == null || !other.isAssignableFrom(removedClass)
                        || inherited(source, attr)) {
                    continue;
                }
                // COMMIT = no auto-flush before the query. A lookup must not write the editor's pending changes as a
                // side effect: they are written by the single flush in ItemService.delete, inside the try/catch that
                // turns a foreign-key error into a 409 (as in ReferenceFinder).
                List<?> holders = em.createQuery("select e from " + source.getName() + " e where e." + attr.getName()
                                + " = :item")
                        .setParameter("item", removed).setFlushMode(FlushModeType.COMMIT).getResultList();
                for (Object result : holders) {
                    // A row first met as a lazy stand-in comes back as that proxy; the field lives on the real object.
                    Object holder = Hibernate.unproxy(result);
                    Object current = get(holder, attr);
                    if (current != null && (current == removed
                            || Objects.equals(util.getIdentifier(current), removedId))) {
                        set(holder, attr, null);
                    }
                }
            }
        }
    }

    /** Through the Java field when the mapping is on a field (an entity may have no setter), else the getter. */
    private static Object get(Object holder, Attribute<?, ?> attr) {
        if (attr.getJavaMember() instanceof Field f) {
            try {
                f.setAccessible(true);
                return f.get(holder);
            } catch (IllegalAccessException e) {
                throw new IllegalStateException("Cannot read " + f, e);
            }
        }
        return PropertyAccessorFactory.forBeanPropertyAccess(holder).getPropertyValue(attr.getName());
    }

    /** The write side of {@link #get}: through the Java field when the mapping is on a field, else the setter. */
    private static void set(Object holder, Attribute<?, ?> attr, Object value) {
        if (attr.getJavaMember() instanceof Field f) {
            try {
                f.setAccessible(true);
                f.set(holder, value);
                return;
            } catch (IllegalAccessException e) {
                throw new IllegalStateException("Cannot write " + f, e);
            }
        }
        PropertyAccessorFactory.forBeanPropertyAccess(holder).setPropertyValue(attr.getName(), value);
    }
}
