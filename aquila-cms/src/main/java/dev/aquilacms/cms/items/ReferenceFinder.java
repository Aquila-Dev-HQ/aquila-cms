package dev.aquilacms.cms.items;

import dev.aquilacms.cms.model.CmsReference;
import dev.aquilacms.cms.model.ReferenceKind;
import dev.aquilacms.cms.repository.CmsReferenceRepository;
import dev.aquilacms.cms.types.CmsLabels;
import dev.aquilacms.cms.types.CmsTypeDescriptor;
import dev.aquilacms.cms.types.CmsTypeRegistry;
import dev.aquilacms.core.EntityRegistry;
import dev.aquilacms.core.ExtensionInfo;
import dev.aquilacms.core.Model;
import jakarta.persistence.CascadeType;
import jakarta.persistence.EntityManager;
import jakarta.persistence.FlushModeType;
import jakarta.persistence.OneToMany;
import jakarta.persistence.metamodel.Attribute;
import jakarta.persistence.metamodel.EntityType;
import java.lang.reflect.AnnotatedElement;
import java.lang.reflect.Field;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;
import org.springframework.transaction.annotation.Transactional;

/**
 * Answers "what still refers to this row?" before a permanent delete.
 *
 * <p>Two sources: (1) every <em>mapped</em> reference, found through JPA's metamodel, and (2) the plain
 * {@code cms_reference} rows (rich-text images, links inside pending edits or lists of records) that have no foreign
 * key.
 *
 * <p>About the metamodel: it is Hibernate's runtime list of every mapped entity and its attributes, each with its Java
 * type and kind ({@code @ManyToOne}, {@code @ManyToMany}...). So it can answer "which attributes point at class X?".
 * It lets the CMS block a delete for entities it has never heard of (a site's comments, menu items), without the site
 * registering anything.
 */
@Transactional(readOnly = true)
public class ReferenceFinder {

    /** {@code via} is "field", "rich text", "pending edit" or "a list field" (a list of records). */
    public record SourceRef(Class<?> sourceClass, long sourceId, String via) {}

    private final EntityManager em;
    private final EntityRegistry entities;
    private final CmsTypeRegistry types;
    private final CmsLabels labels;
    private final CmsReferenceRepository refs;

    public ReferenceFinder(EntityManager em, EntityRegistry entities, CmsTypeRegistry types, CmsLabels labels,
            CmsReferenceRepository refs) {
        this.em = em;
        this.entities = entities;
        this.types = types;
        this.labels = labels;
        this.refs = refs;
    }

    /** Everything that refers to row {@code targetId} of {@code targetClass} (whose {@code cms_reference} alias is {@code targetAlias}). */
    public List<SourceRef> sourcesOf(Class<?> targetClass, String targetAlias, long targetId) {
        Set<SourceRef> out = new LinkedHashSet<>(); // a set: one source holding two fields that point here counts once
        for (EntityType<?> source : em.getMetamodel().getEntities()) {
            for (Attribute<?, ?> attr : source.getAttributes()) {
                if (pointsAt(attr, targetClass) && !ignored(source, attr, targetClass)) {
                    // Plural attributes need a join; singular ones compare the foreign key directly.
                    String jpql = attr.isCollection()
                            ? "select distinct e.id from " + source.getName() + " e join e." + attr.getName()
                                    + " a where a.id = :id"
                            : "select e.id from " + source.getName() + " e where e." + attr.getName() + ".id = :id";
                    // COMMIT = no auto-flush before the query, so a half-modified entity is never written by it.
                    List<Long> ids = em.createQuery(jpql, Long.class).setParameter("id", targetId)
                            .setFlushMode(FlushModeType.COMMIT).getResultList();
                    // An extension row is part of its item and shares its id, so its references are the item's.
                    Class<?> owner = itemClassOf(source.getJavaType());
                    for (Long id : ids) {
                        boolean itself = id == targetId && (owner.isAssignableFrom(targetClass)
                                || targetClass.isAssignableFrom(owner));
                        if (!itself) {
                            out.add(new SourceRef(owner, id, "field"));
                        }
                    }
                }
            }
        }
        for (CmsReference ref : refs.findByTargetTypeAndTargetId(targetAlias, targetId)) {
            // The item's own rows go with it. A media file never matches here: its alias is no type's name.
            if (ref.getSourceId() == targetId && ref.getSourceType().equals(targetAlias)) {
                continue;
            }
            // A row whose source type no longer exists in the code, or whose source item is gone (a site may delete
            // through its own repository, which leaves these rows behind), can't be shown or edited, so it can't
            // block.
            Optional<CmsTypeDescriptor> source = types.find(ref.getSourceType());
            if (source.isPresent() && exists(source.get().entityClass(), ref.getSourceId())) {
                out.add(new SourceRef(source.get().entityClass(), ref.getSourceId(), via(ref.getKind())));
            }
        }
        return new ArrayList<>(out);
    }

    /** The {@link SourceRef#via()} wording for a {@code cms_reference} row of that kind. */
    private static String via(ReferenceKind kind) {
        return switch (kind) {
            case RICH_TEXT -> "rich text";
            case REVISION -> "pending edit";
            case RECORD -> "a list field";
        };
    }

    /**
     * Whether the row exists. A count query rather than {@code em.find}, so nothing is loaded into the persistence
     * context; COMMIT = no auto-flush before it, as for the queries above.
     */
    private boolean exists(Class<?> entityClass, long id) {
        String entity = em.getMetamodel().entity(entityClass).getName();
        return em.createQuery("select count(e) from " + entity + " e where e.id = :id", Long.class)
                .setParameter("id", id).setFlushMode(FlushModeType.COMMIT).getSingleResult() > 0;
    }

    /** The entity an {@code @Extends} class belongs to (same id), or the class itself when it isn't an extension. */
    private Class<?> itemClassOf(Class<?> source) {
        if (!entities.isExtension(source)) {
            return source;
        }
        for (Class<? extends Model> target : entities.modelEntities()) {
            for (ExtensionInfo ext : entities.extensionsOf(target)) {
                if (ext.extensionClass() == source) {
                    return ext.target();
                }
            }
        }
        return source;
    }

    /**
     * True for a relation (many-to-one, one-to-one, many-to-many, element collection) whose other end is the target,
     * held on this side. The inverse side of a one-to-one ({@code mappedBy}) holds no key: the target's own row points
     * at the source, so deleting the target is fine ({@link ItemService#delete} clears the in-memory pointer).
     */
    private static boolean pointsAt(Attribute<?, ?> attr, Class<?> targetClass) {
        boolean relation = switch (attr.getPersistentAttributeType()) {
            case MANY_TO_ONE, MANY_TO_MANY, ELEMENT_COLLECTION -> true;
            case ONE_TO_ONE -> !Associations.isInverseOneToOne(attr);
            default -> false; // basic columns, embedded objects, and the owner side of @OneToMany (which doesn't hold the key)
        };
        return relation && Associations.related(targetClass, Associations.otherEnd(attr));
    }

    /** The relations that must not block: the ones the delete already takes care of. */
    private boolean ignored(EntityType<?> source, Attribute<?, ?> attr, Class<?> targetClass) {
        // Inherited attributes are reported again by every subclass; the superclass query already covers its rows.
        if (Associations.inherited(source, attr)) {
            return true;
        }
        // An extension row is part of the item, and goes with it.
        if (Model.class.isAssignableFrom(targetClass)) {
            for (ExtensionInfo ext : entities.extensionsOf(targetClass.asSubclass(Model.class))) {
                if (ext.extensionClass() == source.getJavaType() && ext.targetField().getName().equals(attr.getName())) {
                    return true;
                }
            }
        }
        // The database removes the referencing row itself: @OnDelete(action = CASCADE) on the referencing side.
        if (attr.getJavaMember() instanceof AnnotatedElement member) {
            OnDelete onDelete = member.getAnnotation(OnDelete.class);
            if (onDelete != null && onDelete.action() == OnDeleteAction.CASCADE) {
                return true;
            }
        }
        return cascadedFromTarget(targetClass, attr.getName(), source.getJavaType());
    }

    /** The target declares {@code @OneToMany(mappedBy = attr)} with REMOVE/ALL or orphanRemoval: deleting it deletes these rows. */
    private static boolean cascadedFromTarget(Class<?> targetClass, String mappedBy, Class<?> sourceClass) {
        for (Class<?> k = targetClass; k != null && k != Object.class; k = k.getSuperclass()) {
            for (Field f : k.getDeclaredFields()) {
                OneToMany inverse = f.getAnnotation(OneToMany.class);
                if (inverse != null && inverse.mappedBy().equals(mappedBy) && elementType(f).isAssignableFrom(sourceClass)
                        && (inverse.orphanRemoval() || Arrays.stream(inverse.cascade())
                                .anyMatch(c -> c == CascadeType.REMOVE || c == CascadeType.ALL))) {
                    return true;
                }
            }
        }
        return false;
    }

    /** The {@code T} of a field declared as {@code Collection<T>}; {@code Object} when it can't be told. */
    private static Class<?> elementType(Field f) {
        if (f.getGenericType() instanceof ParameterizedType p && p.getActualTypeArguments().length == 1) {
            Type arg = p.getActualTypeArguments()[0];
            if (arg instanceof Class<?> c) {
                return c;
            }
        }
        return Object.class;
    }

    /**
     * "Can't delete Hello world: 3 test comments and 1 pending edit refer to it." Labels are lower-case; a managed
     * type uses the site's own wording, an unmanaged class a readable form of its name.
     */
    public String blockedMessage(String title, List<SourceRef> sources) {
        // Count distinct rows per class: one post that is both in a field and in rich text is still one post.
        Map<Class<?>, Set<Long>> perClass = new LinkedHashMap<>();
        Set<String> pending = new LinkedHashSet<>();
        for (SourceRef s : sources) {
            if (s.via().equals("pending edit")) {
                pending.add(s.sourceClass().getName() + "#" + s.sourceId());
            } else {
                perClass.computeIfAbsent(s.sourceClass(), k -> new LinkedHashSet<>()).add(s.sourceId());
            }
        }
        List<String> parts = new ArrayList<>();
        perClass.forEach((cls, ids) -> parts.add(ids.size() + " " + label(cls, ids.size())));
        int pendingCount = pending.size();
        if (pendingCount > 0) {
            parts.add(pendingCount + (pendingCount == 1 ? " pending edit" : " pending edits"));
        }
        int total = perClass.values().stream().mapToInt(Set::size).sum() + pendingCount;
        String joined = parts.size() == 1 ? parts.get(0)
                : String.join(", ", parts.subList(0, parts.size() - 1)) + " and " + parts.get(parts.size() - 1);
        return "Can't delete " + title + ": " + joined + (total == 1 ? " refers" : " refer") + " to it.";
    }

    /**
     * The lower-case name for {@code count} rows of a class: a managed type's own singular or plural label, else a
     * readable form of the class name with an "s" added for more than one.
     */
    private String label(Class<?> cls, int count) {
        Optional<CmsTypeDescriptor> t = types.forClass(cls);
        String one = t.map(labels::typeName).orElseGet(() -> CmsLabels.readable(cls.getSimpleName()))
                .toLowerCase(Locale.ROOT);
        if (count == 1) {
            return one;
        }
        return t.map(d -> labels.typePlural(d).toLowerCase(Locale.ROOT)).orElse(one + "s");
    }
}
