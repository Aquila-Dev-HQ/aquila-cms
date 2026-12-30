package dev.aquilacms.cms.items;

import dev.aquilacms.cms.content.Publishable;
import dev.aquilacms.cms.content.SoftDeletable;
import dev.aquilacms.cms.controller.dto.ItemRequest;
import dev.aquilacms.cms.items.ReferenceFinder.SourceRef;
import dev.aquilacms.cms.repository.CmsRevisionRepository;
import dev.aquilacms.cms.service.CmsConflictException;
import dev.aquilacms.cms.types.CmsTypeDescriptor;
import dev.aquilacms.cms.types.CmsTypeRegistry;
import dev.aquilacms.core.Model;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceException;
import java.lang.reflect.Constructor;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.annotation.Transactional;

/**
 * Creates, loads and updates items of any {@code @CmsType} entity. {@code @Transactional} on the class makes each
 * public method one database transaction: the entity, its extension rows and its references commit together, and an
 * exception rolls all of it back, which is what makes a failed {@link ItemBinder#apply} safe even though it may have
 * half-modified the entity.
 *
 * <p>Nothing here calls {@code save}: a managed entity (one loaded or persisted inside the transaction) is written
 * back by Hibernate on commit if its values have changed since it was loaded ("dirty checking").
 */
@Transactional
public class ItemService {

    private final CmsTypeRegistry types;
    private final ItemBinder binder;
    private final ItemStore store;
    private final RevisionService revisions;
    private final ItemReferences references;
    private final ReferenceFinder finder;
    private final CmsRevisionRepository revisionRows;
    private final EntityManager em;

    public ItemService(CmsTypeRegistry types, ItemBinder binder, ItemStore store, RevisionService revisions,
            ItemReferences references, ReferenceFinder finder, CmsRevisionRepository revisionRows, EntityManager em) {
        this.references = references;
        this.finder = finder;
        this.revisionRows = revisionRows;
        this.types = types;
        this.binder = binder;
        this.store = store;
        this.revisions = revisions;
        this.em = em;
    }

    /** The entity and its extension rows, or a 404. */
    @Transactional(readOnly = true)
    public LoadedItem load(CmsTypeDescriptor t, long id) {
        return store.load(t, id);
    }

    /**
     * Creates an item from a full form and inserts it with its extension rows and its "used by" references. A
     * {@code Publishable} item gets its slug here: the requested one, or one made from the title. An unknown type is a
     * 404; a form with errors is a 400 and nothing is saved.
     */
    public LoadedItem create(String apiId, ItemRequest req) {
        CmsTypeDescriptor t = types.get(apiId);
        LoadedItem item = new LoadedItem(t, newInstance(t), Map.of());
        Set<Long> media = binder.apply(item, dataOf(req), BindMode.STRICT);
        if (item.entity() instanceof Publishable p) {
            p.getPublication().setSlug(resolveSlug(t, null, req.slug(), binder.title(item)));
        }
        // The owner first: its IDENTITY id is assigned by the INSERT that persist runs now, and a new extension
        // (@MapsId) copies that id, so it can only be persisted afterwards.
        em.persist(item.entity());
        store.persistNewExtensions(item);
        store.recordRichTextMedia(t, item.entity().getId(), media);
        store.recordRecordTargets(t, item.entity().getId(), binder.recordTargets(item));
        return item;
    }

    /**
     * Saves a full form over an existing item. A draft (or an item of a type without a draft stage) is changed in
     * place and returned as the managed item. A published item's row is left alone: the edit becomes its pending
     * revision, and what comes back is the detached {@link RevisionService#workingCopy}, the item as the editor now
     * sees it.
     */
    public LoadedItem update(String apiId, long id, ItemRequest req) {
        CmsTypeDescriptor t = types.get(apiId);
        LoadedItem item = store.load(t, id);
        if (item.entity() instanceof Publishable p && p.getPublication().isPublished()) {
            // A live item is not edited in place: the edit is kept as a pending revision until Publish.
            revisions.savePending(item, req);
            return revisions.workingCopy(t, id);
        }
        Set<Long> media = binder.apply(item, dataOf(req), BindMode.STRICT);
        // A blank slug on update means "keep"; the slug never follows the title.
        if (item.entity() instanceof Publishable p && req.slug() != null && !req.slug().isBlank()
                && !req.slug().equals(p.getPublication().getSlug())) {
            p.getPublication().setSlug(resolveSlug(t, id, req.slug(), null));
        }
        store.persistNewExtensions(item);
        store.recordRichTextMedia(t, id, media);
        store.recordRecordTargets(t, id, binder.recordTargets(item));
        return item;
    }

    /**
     * Moves an item to the trash. The row stays and its content is not touched, so nothing can break and the
     * slug stays taken. The item keeps its status and any pending revision.
     */
    public LoadedItem trash(String apiId, long id) {
        CmsTypeDescriptor t = types.get(apiId);
        if (!t.softDeletable()) {
            throw new CmsConflictException(apiId + " has no trash; delete it instead");
        }
        LoadedItem item = store.load(t, id);
        SoftDeletable s = (SoftDeletable) item.entity();
        if (!s.isTrashed()) {
            setDeletedAt(item, Instant.now().truncatedTo(ChronoUnit.MICROS));
        }
        return item;
    }

    /** Takes an item out of the trash. One that is not trashed, or whose type has no trash, is returned as it is. */
    public LoadedItem restore(String apiId, long id) {
        CmsTypeDescriptor t = types.get(apiId);
        LoadedItem item = store.load(t, id);
        if (item.entity() instanceof SoftDeletable s && s.isTrashed()) {
            setDeletedAt(item, null);
        }
        return item;
    }

    /**
     * Writes {@code deleted_at} (and {@code updated_at}, by hand) with a bulk UPDATE statement, then refreshes the
     * entity. The statement is not a change to the loaded entity: it goes straight to SQL, so Hibernate never
     * dirty-checks the entity and its commit-time Bean Validation and the {@code @PreUpdate} callback (which would
     * have set {@code updatedAt}) do not run. That is the point: trashing or restoring never looks at the item's
     * content, so a broken legacy row can still be trashed, and it is why {@code updatedAt} is set here.
     * The refresh re-reads the row so the in-memory copy matches it. After a restore every {@code SoftDeletion} column
     * is null, so the refresh leaves the field itself null (Hibernate loads an all-null embeddable as null);
     * {@link SoftDeletable#isTrashed()} allows for that, so read it through there.
     */
    private void setDeletedAt(LoadedItem item, Instant deletedAt) {
        String entityName = em.getMetamodel().entity(item.type().entityClass()).getName();
        em.createQuery("update " + entityName + " e set e.softDeletion.deletedAt = :at, e.updatedAt = :now"
                        + " where e.id = :id")
                .setParameter("at", deletedAt)
                .setParameter("now", Instant.now().truncatedTo(ChronoUnit.MICROS))
                .setParameter("id", item.entity().getId())
                .executeUpdate();
        em.refresh(item.entity());
    }

    /**
     * Delete from the admin's point of view: a trashable type goes to the trash, unless {@code permanent} (which is
     * only allowed from the trash). A type without a trash is deleted for good straight away. A permanent delete is
     * refused while anything still refers to the item.
     */
    public void delete(String apiId, long id, boolean permanent) {
        CmsTypeDescriptor t = types.get(apiId);
        if (t.softDeletable()) {
            if (!permanent) {
                trash(apiId, id);
                return;
            }
            if (!((SoftDeletable) store.load(t, id).entity()).isTrashed()) {
                throw new CmsConflictException("move it to the trash first");
            }
        }
        LoadedItem item = store.load(t, id);
        List<SourceRef> sources = finder.sourcesOf(t.entityClass(), t.apiId(), id);
        if (!sources.isEmpty()) {
            throw new CmsConflictException(finder.blockedMessage(binder.title(item), sources));
        }
        // The item's own bookkeeping, then its extension rows (they hold a foreign key to it), then the item.
        references.deleteAll(t, id);
        revisionRows.deleteByEntityTypeAndEntityId(t.apiId(), id);
        // A two-way @OneToOne loaded with the item (EAGER) still points back at it: clear those in-memory pointers, or
        // the flush below fails. No SQL writes and nothing else deleted, but one SELECT per inverse relation that
        // targets the type; see Associations.clearInverseOneToOnes.
        item.extensions().forEach(ext -> Associations.clearInverseOneToOnes(em, ext));
        Associations.clearInverseOneToOnes(em, item.entity());
        item.extensions().forEach(em::remove);
        em.remove(item.entity());
        try {
            // Flush now (instead of at commit) so a database foreign-key error is caught here, as a 409.
            em.flush();
        } catch (DataIntegrityViolationException | PersistenceException e) {
            // Hibernate 7 throws its own ConstraintViolationException (a PersistenceException) straight out of flush:
            // Spring only translates to DataIntegrityViolationException inside repositories. Either one means a
            // reference the metamodel scan can't see (a plain id column with a foreign key); anything else is a real error.
            if (e instanceof DataIntegrityViolationException || e instanceof ConstraintViolationException
                    || e.getCause() instanceof ConstraintViolationException) {
                throw new CmsConflictException("still in use");
            }
            throw e;
        }
    }

    /** See {@link ItemStore#resolveSlug}. */
    public String resolveSlug(CmsTypeDescriptor t, Long selfId, String requested, String title) {
        return store.resolveSlug(t, selfId, requested, title);
    }

    /** The request's field values; a request without {@code data} counts as an empty form. */
    private static Map<String, Object> dataOf(ItemRequest req) {
        return req.data() == null ? Map.of() : req.data();
    }

    /** The entity class may have a non-public no-arg constructor (JPA only needs it to exist). */
    private static Model newInstance(CmsTypeDescriptor t) {
        try {
            Constructor<? extends Model> c = t.entityClass().getDeclaredConstructor();
            c.setAccessible(true);
            return c.newInstance();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot create " + t.entityClass().getName()
                    + "; it needs a no-argument constructor", e);
        }
    }
}
