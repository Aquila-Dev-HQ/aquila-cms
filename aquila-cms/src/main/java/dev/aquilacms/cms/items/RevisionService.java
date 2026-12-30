package dev.aquilacms.cms.items;

import dev.aquilacms.cms.content.Publishable;
import dev.aquilacms.cms.content.Publication;
import dev.aquilacms.cms.content.PublicationStatus;
import dev.aquilacms.cms.controller.dto.ItemRequest;
import dev.aquilacms.cms.items.values.FieldConverters;
import dev.aquilacms.cms.items.values.TargetRef;
import dev.aquilacms.cms.model.CmsRevision;
import dev.aquilacms.cms.model.ReferenceKind;
import dev.aquilacms.cms.model.RevisionState;
import dev.aquilacms.cms.repository.CmsRevisionRepository;
import dev.aquilacms.cms.service.CmsConflictException;
import dev.aquilacms.cms.types.CmsFieldDescriptor;
import dev.aquilacms.cms.types.CmsTypeDescriptor;
import dev.aquilacms.cms.types.CmsTypeRegistry;
import dev.aquilacms.core.Model;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.hibernate.Hibernate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Pending revisions and the publish life cycle. Saving an edit of a <em>published</em> item does not
 * touch its row: the validated form is kept as JSON in {@code cms_revision} until Publish applies it.
 *
 * <p>Each public method is one transaction. Because exceptions roll it back, a validation error thrown after the
 * binder half-modified a managed entity never reaches the database (see {@link ItemBinder#apply}).
 */
@Transactional
public class RevisionService {

    private static final Logger log = LoggerFactory.getLogger(RevisionService.class);

    // The CMS's own mapper, private like the old JsonMapConverter's: the host's mapper may use another naming
    // strategy or modules, and the stored JSON must not depend on them. It is not exposed as a bean either.
    private static final JsonMapper MAPPER = JsonMapper.builder().build();
    // Tells Jackson the generic type to read a revision's JSON into; a LinkedHashMap keeps the keys in stored order.
    private static final TypeReference<LinkedHashMap<String, Object>> MAP = new TypeReference<>() {};

    private final CmsTypeRegistry types;
    private final ItemBinder binder;
    private final ItemStore store;
    private final ItemReferences references;
    private final CmsRevisionRepository revisions;
    private final FieldConverters converters;
    private final EntityManager em;
    private final ApplicationEventPublisher events;

    public RevisionService(CmsTypeRegistry types, ItemBinder binder, ItemStore store, ItemReferences references,
            CmsRevisionRepository revisions, FieldConverters converters, EntityManager em,
            ApplicationEventPublisher events) {
        this.types = types;
        this.binder = binder;
        this.store = store;
        this.references = references;
        this.revisions = revisions;
        this.converters = converters;
        this.em = em;
        this.events = events; // the application context itself, which passes each event to its listeners
    }

    /** The pending edit as a request ({@code slug} only when it differs from the live one), if there is one. */
    @Transactional(readOnly = true)
    public Optional<ItemRequest> pending(CmsTypeDescriptor t, long id) {
        return find(t, id).map(this::parse);
    }

    /**
     * Keeps an edit of a published item as its pending revision. {@code live} must be the item as just loaded
     * (unmodified); it is detached here and must not be used afterwards.
     */
    public void savePending(LoadedItem live, ItemRequest req) {
        CmsTypeDescriptor t = live.type();
        long id = live.entity().getId();

        // 1. Load every collection now, then detach. A detached entity is no longer tracked by the persistence
        // context, so Hibernate never writes it, however it is modified; but a lazy collection can't be read once
        // detached (Hibernate has no session left to fetch it with), hence the initialize first.
        initializeCollections(live);
        em.detach(live.entity());
        live.extensions().forEach(em::detach);

        // 2. Validate the edit exactly like a direct save, on the throwaway copy. A failure throws, and the
        // revision and the live rows are untouched because nothing here ever wrote them.
        Optional<CmsRevision> existing = find(t, id);
        Set<Long> richTextMedia = binder.apply(live, req.data() == null ? Map.of() : req.data(), BindMode.STRICT,
                existing.map(rev -> parse(rev).data()).orElse(Map.of()));
        String liveSlug = ((Publishable) live.entity()).getPublication().getSlug();
        String slug = null;
        if (req.slug() != null && !req.slug().isBlank() && !req.slug().equals(liveSlug)) {
            slug = store.resolveSlug(t, id, req.slug(), null);
        }

        // 3. Compare with the live row, freshly read (the detached copy is not in the persistence context any
        // more, so find goes back to the database).
        LoadedItem reloaded = store.load(t, id);
        if (slug == null && same(binder.toRequest(live), binder.toRequest(reloaded))) {
            // Nothing pending any more, so no REVISION references either: the live item's own media are tracked
            // by the live row, and a stale "pending edit" use would block deleting them for good.
            existing.ifPresent(revisions::delete);
            references.replace(t, id, ReferenceKind.REVISION, Set.of());
        } else {
            String json = MAPPER.writeValueAsString(entryOf(slug, binder.toDraft(live)));
            if (existing.isPresent()) {
                existing.get().setDataJson(json);
            } else {
                revisions.save(new CmsRevision(t.apiId(), id, json));
            }
            // 4. The media and items the pending values point at (converters), plus the library images embedded in
            // pending rich text, so the media library knows they are in use.
            Set<TargetRef> refs = new LinkedHashSet<>();
            for (CmsFieldDescriptor f : t.fields()) {
                refs.addAll(converters.get(f.type()).references(get(live, f), f, types));
            }
            richTextMedia.forEach(m -> refs.add(new TargetRef(TargetRef.MEDIA, m)));
            references.replace(t, id, ReferenceKind.REVISION, refs);
        }

        // 5. Deliberately no flush and no save of the copy: it is detached, and flushing it (or letting a query
        // auto-flush it) would write the half-applied edit over the live row. Every query run above that could
        // see it uses flush mode COMMIT (see ItemStore.taken).
    }

    /** The live item, or a detached copy with the pending revision laid over it. For reading only. */
    @Transactional(readOnly = true)
    public LoadedItem workingCopy(CmsTypeDescriptor t, long id) {
        LoadedItem live = store.load(t, id);
        Optional<CmsRevision> rev = find(t, id);
        if (rev.isEmpty()) {
            return live;
        }
        ItemRequest r = parse(rev.get());
        initializeCollections(live);
        Map<String, Object> data = replay(live, r);
        em.detach(live.entity());
        live.extensions().forEach(em::detach);
        // LENIENT skips bad values, so an old revision still shows what it can.
        binder.apply(live, data, BindMode.LENIENT, r.data());
        if (r.slug() != null) {
            ((Publishable) live.entity()).getPublication().setSlug(r.slug());
        }
        return live;
    }

    /**
     * Makes an item live: applies its pending edit, if any, to its row, or publishes a draft. Either way the item is
     * validated in full first and its slug checked again; a failure is a 400 and nothing changes. The first publish
     * sets {@code publishedAt}. Listeners of {@link ItemPublished} are then called, inside this transaction. An
     * item that is already published and has no pending edit is returned as it is, with no event. A type that is not
     * {@code Publishable} is a 409.
     */
    public LoadedItem publish(String apiId, long id) {
        CmsTypeDescriptor t = publishable(apiId);
        LoadedItem item = store.load(t, id);
        Publication pub = ((Publishable) item.entity()).getPublication();
        boolean hadRevision = applyPending(item, BindMode.STRICT);
        if (pub.isPublished() && !hadRevision) {
            return item;
        }
        // A revision was validated when applied, but a draft with no revision never was (it may predate the entity's
        // rules or come from outside the CMS). A 400 here rolls back, and the item stays a draft.
        binder.validate(item);
        pub.setStatus(PublicationStatus.PUBLISHED);
        if (pub.getPublishedAt() == null) {
            // Truncated because the column and the entity timestamps hold microseconds.
            pub.setPublishedAt(Instant.now().truncatedTo(ChronoUnit.MICROS));
        }
        // Listeners run here and now, in this transaction (see ItemPublished).
        events.publishEvent(new ItemPublished(t, item.entity()));
        return item;
    }

    /**
     * Takes an item offline: it becomes a draft again, with its pending edit, if any, applied to its row (a draft is
     * edited in place, so it can't keep one). {@code publishedAt} is kept. A type that is not {@code Publishable} is a
     * 409.
     */
    public LoadedItem unpublish(String apiId, long id) {
        CmsTypeDescriptor t = publishable(apiId);
        LoadedItem item = store.load(t, id);
        // Same checks as publish: an invalid row is a 400 with field errors, not a commit-time failure. But a value
        // that is no longer one of its field's options is let through, in the row and in the pending edit. That rule is
        // the CMS's own, so it can't fail the commit, and it must not keep an item online that nobody can show. Publish
        // still refuses it.
        applyPending(item, BindMode.STRICT_EXCEPT_OPTIONS);
        binder.validateExceptOptions(item);
        ((Publishable) item.entity()).getPublication().setStatus(PublicationStatus.DRAFT);
        return item;
    }

    /**
     * Throws away the item's pending edit and the references it held, and returns the live item, which was never
     * touched. A 409 when there is no pending edit or the type is not {@code Publishable}.
     */
    public LoadedItem discard(String apiId, long id) {
        CmsTypeDescriptor t = publishable(apiId);
        LoadedItem item = store.load(t, id);
        CmsRevision rev = find(t, id).orElseThrow(() -> new CmsConflictException("no unpublished changes"));
        revisions.delete(rev);
        references.replace(t, id, ReferenceKind.REVISION, Set.of());
        return item;
    }

    /**
     * Rewrites one field inside the pending edits of the given items, for a rule that spans items (only one may have a
     * flag set): otherwise publishing an older edit later would bring the old value back. Where such an edit holds
     * {@code field} with a different value, it gets {@code value}. An edit that then no longer differs from its live
     * item is deleted, as {@link #savePending} does, so the item doesn't show unpublished changes that aren't there.
     * So change the live items first, if the rule changes them too. Edits without the field, and live rows, are left
     * alone.
     *
     * <p>{@code value} is the entity's Java value (a {@code Boolean}, a {@code LocalDate}); it is stored in the shape a
     * form would send, as a normal save stores it. It is not validated here, only when the edit is published, and the
     * "used by" records are not recalculated, so don't use this for media, link or rich-text fields, or for lists
     * of records.
     *
     * @param itemIds the items whose pending edits may be changed; those without one are skipped
     * @return how many pending edits were changed or deleted
     */
    public int setInPending(CmsTypeDescriptor t, String field, Object value, Collection<Long> itemIds) {
        CmsFieldDescriptor f = t.field(field)
                .orElseThrow(() -> new IllegalArgumentException(t.apiId() + " has no field " + field));
        if (itemIds.isEmpty()) {
            return 0;
        }
        Object stored = converters.get(f.type()).toRequest(value, f);
        int changed = 0;
        for (CmsRevision rev : revisions.findByEntityTypeAndStateAndEntityIdIn(t.apiId(), RevisionState.PENDING,
                itemIds)) {
            ItemRequest r = parse(rev);
            if (!r.data().containsKey(field)) {
                continue;
            }
            boolean differs = !same(binder.upToDate(r.data().get(field), f), stored);
            Map<String, Object> data = new LinkedHashMap<>(r.data());
            data.put(field, stored);
            ItemRequest edit = new ItemRequest(r.slug(), data);
            if (changesNothing(t, rev.getEntityId(), edit)) {
                revisions.delete(rev);
                references.replace(t, rev.getEntityId(), ReferenceKind.REVISION, Set.of());
                changed++;
            } else if (differs) {
                // The revision is a managed entity: Hibernate writes the change at commit, no save() needed.
                rev.setDataJson(MAPPER.writeValueAsString(entryOf(r.slug(), data)));
                changed++;
            }
        }
        return changed;
    }

    /** Whether publishing the edit would leave the live item as it is. */
    private boolean changesNothing(CmsTypeDescriptor t, long id, ItemRequest edit) {
        LoadedItem live = store.load(t, id);
        Map<String, Object> data = replay(live, edit);
        // A stored edit can be older than the record classes, while the live side always has today's keys.
        live.type().fields().forEach(f -> data.computeIfPresent(f.name(), (name, value) -> binder.upToDate(value, f)));
        return edit.slug() == null && same(data, binder.toRequest(live));
    }

    /**
     * Applies the item's pending revision, if any, onto the managed entity and deletes it. Returns whether there was
     * one. A failure (400) rolls everything back, so the revision survives for the editor to fix.
     */
    private boolean applyPending(LoadedItem item, BindMode mode) {
        CmsTypeDescriptor t = item.type();
        long id = item.entity().getId();
        Publication pub = ((Publishable) item.entity()).getPublication();
        Optional<CmsRevision> rev = find(t, id);
        if (rev.isPresent()) {
            ItemRequest r = parse(rev.get());
            // A value that no longer fits its field is a 400 from the strict apply, on that field.
            Set<Long> media = binder.apply(item, replay(item, r), mode, r.data());
            store.persistNewExtensions(item);
            store.recordRichTextMedia(t, id, media);
            store.recordRecordTargets(t, id, binder.recordTargets(item));
            if (r.slug() != null) {
                pub.setSlug(r.slug());
            }
            revisions.delete(rev.get());
            references.replace(t, id, ReferenceKind.REVISION, Set.of());
        }
        // The slug may have been taken since the edit was saved, so check it again (excluding the item itself).
        pub.setSlug(store.resolveSlug(t, id, pub.getSlug(), binder.title(item)));
        return rev.isPresent();
    }

    /**
     * The form a stored revision stands for, laid over the live item. A revision can be older than the entity's code:
     * a key that is no longer a field is dropped, and a field added since it was saved has no key at all. The binder
     * reads a missing key as "cleared" (a request is the whole form), so replaying the bare revision would wipe those
     * new fields; starting from the live values keeps them. Must run before the item is modified.
     */
    private Map<String, Object> replay(LoadedItem live, ItemRequest revision) {
        Map<String, Object> data = new LinkedHashMap<>(binder.toRequest(live));
        Map<String, Object> known = new LinkedHashMap<>(revision.data());
        known.keySet().removeIf(k -> live.type().field(k).isEmpty());
        data.putAll(known);
        return data;
    }

    /**
     * Logs once at startup when revisions refer to types the code no longer has; everything else ignores them.
     *
     * <p>{@code @EventListener} subscribes a bean method to an event Spring publishes, here the one that the
     * parameter of the annotation names. {@code ApplicationReadyEvent} fires once, after the application has fully
     * started (Flyway has migrated, every bean is built), which suits a check that only warns: unlike the startup
     * errors, an orphan revision is no reason to stop the site.
     */
    @EventListener(ApplicationReadyEvent.class)
    public void warnAboutOrphanRevisions() {
        List<String> orphans = new ArrayList<>();
        long total = 0;
        for (Object[] row : revisions.countByEntityType()) {
            if (types.find((String) row[0]).isEmpty()) {
                orphans.add(row[0] + " (" + row[1] + ")");
                total += (Long) row[1];
            }
        }
        if (!orphans.isEmpty()) {
            log.warn("{} pending revisions refer to unknown types: {}; they are ignored", total, String.join(", ", orphans));
        }
    }

    /** The type, which must have a draft stage: a 404 when it is unknown, a 409 when it is not {@code Publishable}. */
    private CmsTypeDescriptor publishable(String apiId) {
        CmsTypeDescriptor t = types.get(apiId);
        if (!t.publishable()) {
            throw new CmsConflictException(apiId + " can't be published");
        }
        return t;
    }

    /** The item's pending revision row, if it has one. */
    private Optional<CmsRevision> find(CmsTypeDescriptor t, long id) {
        return revisions.findByEntityTypeAndEntityIdAndState(t.apiId(), id, RevisionState.PENDING);
    }

    /** The shape a revision is stored in: {@code {"slug": ..., "data": {...}}}, the slug null when unchanged. */
    private static Map<String, Object> entryOf(String slug, Map<String, Object> data) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("slug", slug);
        out.put("data", data);
        return out;
    }

    /** The stored JSON back as a request; the reverse of {@link #entryOf}. Data that is not a map reads as empty. */
    private ItemRequest parse(CmsRevision rev) {
        Map<String, Object> json = MAPPER.readValue(rev.getDataJson(), MAP);
        Object slug = json.get("slug");
        Object data = json.get("data");
        @SuppressWarnings("unchecked")
        Map<String, Object> map = data instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
        return new ItemRequest(slug instanceof String s ? s : null, map);
    }

    /** Loads every collection-typed field (tags, links, lists of records) that is still lazy, ahead of a detach. */
    private void initializeCollections(LoadedItem item) {
        for (CmsFieldDescriptor f : item.type().fields()) {
            if (Collection.class.isAssignableFrom(f.javaType())) {
                Hibernate.initialize(get(item, f));
            }
        }
    }

    /** The field's value, from the entity or the extension that declares it; null when that extension has no row. */
    private static Object get(LoadedItem item, CmsFieldDescriptor f) {
        Model owner = item.entity();
        if (!f.owner().isInstance(owner)) {
            owner = item.extension(f.owner().asSubclass(Model.class)).orElse(null);
        }
        return owner == null ? null : ItemBinder.valueOf(owner, f);
    }

    /** Equality of two request-shaped values, comparing numbers by value (1.5 equals 1.50). */
    private static boolean same(Object a, Object b) {
        if (a instanceof Map<?, ?> x && b instanceof Map<?, ?> y) {
            return x.keySet().equals(y.keySet()) && x.keySet().stream().allMatch(k -> same(x.get(k), y.get(k)));
        }
        if (a instanceof List<?> x && b instanceof List<?> y) {
            return x.size() == y.size() && java.util.stream.IntStream.range(0, x.size()).allMatch(i -> same(x.get(i), y.get(i)));
        }
        if (a instanceof Number x && b instanceof Number y) {
            return new BigDecimal(x.toString()).compareTo(new BigDecimal(y.toString())) == 0;
        }
        return java.util.Objects.equals(a, b);
    }
}
