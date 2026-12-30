package dev.aquilacms.cms.items;

import dev.aquilacms.cms.items.values.TargetRef;
import dev.aquilacms.cms.model.ReferenceKind;
import dev.aquilacms.cms.service.CmsNotFoundException;
import dev.aquilacms.cms.service.CmsValidationException;
import dev.aquilacms.cms.service.Slugs;
import dev.aquilacms.cms.types.CmsTypeDescriptor;
import dev.aquilacms.core.ExtensionInfo;
import dev.aquilacms.core.Model;
import jakarta.persistence.EntityManager;
import jakarta.persistence.FlushModeType;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import org.springframework.transaction.annotation.Transactional;

/**
 * The small pieces of item handling that both {@link ItemService} and {@link RevisionService} need: loading an item,
 * choosing its slug, and saving what a bind produced.
 *
 * <p>Why it exists: {@code ItemService.update} hands a published item to {@code RevisionService}, which in turn needs
 * to load items and check slugs. If it asked {@code ItemService} for them, the two beans would each need the other to
 * exist first, and Spring refuses that circular constructor injection. Moving the shared pieces into this third bean
 * makes the dependencies a one-way tree: {@code ItemService -> RevisionService -> ItemStore} and
 * {@code ItemService -> ItemStore}.
 */
@Transactional
public class ItemStore {

    private final EntityManager em;
    private final ItemReferences references;

    public ItemStore(EntityManager em, ItemReferences references) {
        this.em = em;
        this.references = references;
    }

    /** The entity and its extension rows, or a 404. {@code find} is a primary-key lookup. */
    @Transactional(readOnly = true)
    public LoadedItem load(CmsTypeDescriptor t, long id) {
        Model entity = em.find(t.entityClass(), id);
        if (entity == null) {
            throw new CmsNotFoundException(t.apiId() + " #" + id + " not found");
        }
        Map<Class<? extends Model>, Model> extensions = new LinkedHashMap<>();
        for (ExtensionInfo info : t.extensions()) {
            // An extension shares the entity's id, so its row is found by the same key (null when never saved).
            Model ext = em.find(info.extensionClass(), id);
            if (ext != null) {
                extensions.put(info.extensionClass(), ext);
            }
        }
        return new LoadedItem(t, entity, extensions);
    }

    /**
     * Wraps already-loaded entities (a search page) with their extension rows. One query per extension class using
     * {@code id in (...)}, not one per item, so a page of 100 posts costs a handful of queries. Loading each post's
     * extension in a loop would cost one query for the page and then one more per post (the "N+1" problem).
     */
    @Transactional(readOnly = true)
    public List<LoadedItem> wrapAll(CmsTypeDescriptor t, List<? extends Model> entities) {
        Map<Class<? extends Model>, Map<Long, Model>> byExtension = new LinkedHashMap<>();
        if (!entities.isEmpty()) {
            List<Long> ids = entities.stream().map(Model::getId).toList();
            for (ExtensionInfo info : t.extensions()) {
                Map<Long, Model> rows = new LinkedHashMap<>();
                for (Model ext : extensionRows(info.extensionClass(), ids)) {
                    rows.put(ext.getId(), ext);
                }
                byExtension.put(info.extensionClass(), rows);
            }
        }
        List<LoadedItem> out = new ArrayList<>();
        for (Model entity : entities) {
            Map<Class<? extends Model>, Model> extensions = new LinkedHashMap<>();
            byExtension.forEach((cls, rows) -> {
                Model ext = rows.get(entity.getId());
                if (ext != null) {
                    extensions.put(cls, ext);
                }
            });
            out.add(new LoadedItem(t, entity, extensions));
        }
        return out;
    }

    /** The rows of one extension class whose id is among {@code ids}, in one query. */
    private <E extends Model> List<E> extensionRows(Class<E> type, List<Long> ids) {
        CriteriaBuilder cb = em.getCriteriaBuilder();
        CriteriaQuery<E> q = cb.createQuery(type);
        Root<E> root = q.from(type);
        return em.createQuery(q.select(root).where(root.get("id").in(ids))).getResultList();
    }

    /**
     * A blank {@code requested} slug is made from the title, with -2, -3... on a collision. A given one must be
     * valid and unused. Every row counts, trashed ones included, so restoring never creates a clash.
     */
    public String resolveSlug(CmsTypeDescriptor t, Long selfId, String requested, String title) {
        if (requested != null && !requested.isBlank()) {
            if (!Slugs.isValid(requested)) {
                throw new CmsValidationException(Map.of("slug", "invalid"));
            }
            if (taken(t, selfId, requested)) {
                throw new CmsValidationException(Map.of("slug", "already in use"));
            }
            return requested;
        }
        String base = Slugs.fromTitle(title);
        String candidate = base;
        for (int n = 2; taken(t, selfId, candidate); n++) {
            String suffix = "-" + n;
            String head = base.length() + suffix.length() > Slugs.MAX_LENGTH
                    ? base.substring(0, Slugs.MAX_LENGTH - suffix.length()).replaceAll("-+$", "")
                    : base;
            candidate = head + suffix;
        }
        return candidate;
    }

    /**
     * Counts rows with the slug through the Criteria API (queries built from Java objects instead of a string),
     * because the entity class is only known at runtime and "publication.slug" lives in an embedded object.
     */
    private boolean taken(CmsTypeDescriptor t, Long selfId, String slug) {
        CriteriaBuilder cb = em.getCriteriaBuilder();
        CriteriaQuery<Long> q = cb.createQuery(Long.class);
        Root<? extends Model> root = q.from(t.entityClass());
        Predicate sameSlug = cb.equal(root.get("publication").get("slug"), slug);
        q.select(cb.count(root)).where(selfId == null ? sameSlug : cb.and(sameSlug, cb.notEqual(root.get("id"), selfId)));
        // COMMIT = don't auto-flush pending edits before this query, so a half-applied item is never written by it.
        return em.createQuery(q).setFlushMode(FlushModeType.COMMIT).getSingleResult() > 0;
    }

    /** Inserts the extension rows that a bind created. The entity must be persisted already, as they copy its id. */
    void persistNewExtensions(LoadedItem item) {
        for (Model ext : item.extensions()) {
            if (!em.contains(ext)) { // loaded rows are already managed; only just-created ones need persist
                em.persist(ext);
            }
        }
    }

    /** Makes the item's rich-text references exactly these library media, as returned by {@link ItemBinder#apply}. */
    void recordRichTextMedia(CmsTypeDescriptor t, long id, Set<Long> mediaIds) {
        Set<TargetRef> targets = new LinkedHashSet<>();
        mediaIds.forEach(m -> targets.add(new TargetRef(TargetRef.MEDIA, m)));
        references.replace(t, id, ReferenceKind.RICH_TEXT, targets);
    }

    /** What the item's lists of records refer to ({@link ItemBinder#recordTargets}). */
    void recordRecordTargets(CmsTypeDescriptor t, long id, Set<TargetRef> targets) {
        references.replace(t, id, ReferenceKind.RECORD, targets);
    }
}
