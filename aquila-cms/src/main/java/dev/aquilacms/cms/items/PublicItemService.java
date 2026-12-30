package dev.aquilacms.cms.items;

import dev.aquilacms.cms.content.Publishable;
import dev.aquilacms.cms.controller.dto.EntryPage;
import dev.aquilacms.cms.controller.dto.PublicEntry;
import dev.aquilacms.cms.controller.dto.PublicType;
import dev.aquilacms.cms.controller.dto.PublicType.PublicField;
import dev.aquilacms.cms.controller.dto.PublicType.PublicRecord;
import dev.aquilacms.cms.items.values.LinkTargets;
import dev.aquilacms.cms.items.values.ReadMode;
import dev.aquilacms.cms.records.CmsRecordRegistry;
import dev.aquilacms.cms.records.RecordDescriptor;
import dev.aquilacms.cms.service.CmsNotFoundException;
import dev.aquilacms.cms.service.CmsValidationException;
import dev.aquilacms.cms.types.CmsFieldDescriptor;
import dev.aquilacms.cms.types.CmsLabels;
import dev.aquilacms.cms.types.CmsOptionSources;
import dev.aquilacms.cms.types.CmsTypeDescriptor;
import dev.aquilacms.cms.types.CmsTypeRegistry;
import dev.aquilacms.cms.types.FieldOptions;
import dev.aquilacms.core.Model;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.transaction.annotation.Transactional;

/**
 * The read side for host sites: what the public API may show. Every method is one read-only transaction and builds
 * the whole response inside it (like {@code AdminItemAssembler}): a link field such as {@code author} is a lazy
 * relation that Hibernate only fetches while a session is open, and the CMS must not rely on the host leaving
 * {@code spring.jpa.open-in-view} switched on (the setting that keeps the session open for the whole request).
 *
 * <p>Which rows are visible is decided in {@link ItemSearch} (lists) and {@link LinkTargets#visibleInPublic} (single
 * items and links), so the list, the single item and a link to it always agree.
 */
@Transactional(readOnly = true)
public class PublicItemService {

    /** Query parameters with a meaning of their own; every other parameter is an equality filter on a field. */
    private static final Set<String> RESERVED = Set.of("limit", "offset", "sort");

    private final CmsTypeRegistry types;
    private final ItemSearch search;
    private final ItemStore store;
    private final ItemRepositories repositories;
    private final ItemBinder binder;
    private final CmsLabels labels;
    private final CmsOptionSources optionSources;

    private final CmsRecordRegistry records;

    public PublicItemService(CmsTypeRegistry types, ItemSearch search, ItemStore store, ItemRepositories repositories,
            ItemBinder binder, CmsLabels labels, CmsOptionSources optionSources, CmsRecordRegistry records) {
        this.records = records;
        this.types = types;
        this.search = search;
        this.store = store;
        this.repositories = repositories;
        this.binder = binder;
        this.labels = labels;
        this.optionSources = optionSources;
    }

    /** {@code limit}, {@code offset} and {@code sort} are reserved; the other parameters filter. */
    public EntryPage list(String apiId, Map<String, String> params) {
        CmsTypeDescriptor t = publicType(apiId);
        Map<String, String> errors = new LinkedHashMap<>();
        int limit = number(params, "limit", ItemSearch.defaultLimit(Audience.PUBLIC), 1, errors);
        long offset = number(params, "offset", 0, 0, errors);
        if (!errors.isEmpty()) {
            throw new CmsValidationException(errors);
        }
        Map<String, String> filters = new LinkedHashMap<>(params);
        filters.keySet().removeAll(RESERVED);
        ItemPage page = search.search(t, new ItemQuery(null, null, filters, params.get("sort"), offset, limit),
                Audience.PUBLIC);
        return new EntryPage(page.items().stream().map(this::entry).toList(), page.total());
    }

    /** By slug for a {@code Publishable} type, else by id (anything that is not a number is simply not found). */
    public PublicEntry get(String apiId, String key) {
        CmsTypeDescriptor t = publicType(apiId);
        LoadedItem item;
        if (t.publishable()) {
            Model found = repositories.forType(t)
                    .findOne((root, q, cb) -> cb.equal(root.get("publication").get("slug"), key))
                    .orElseThrow(() -> notFound(apiId, key));
            item = store.wrapAll(t, List.of(found)).get(0);
        } else {
            item = store.load(t, parseId(apiId, key));
        }
        // Drafts and trashed items answer exactly like a missing one.
        if (!LinkTargets.visibleInPublic(types, item.entity())) {
            throw notFound(apiId, key);
        }
        return entry(item);
    }

    /**
     * The type's public schema: its name and description, its fields and the record classes that its lists of records
     * can hold. A 404 for a type the public API doesn't serve.
     */
    public PublicType type(String apiId) {
        CmsTypeDescriptor t = publicType(apiId);
        // Only the fields the public API shows (CmsTypeRegistry.inPublicApi), the same ones entry data carries, in the
        // type and in its records.
        List<PublicField> fields = types.publicFields(t).stream().map(this::field).toList();
        Map<String, PublicRecord> byName = new LinkedHashMap<>();
        for (RecordDescriptor r : records.reachableFrom(t)) {
            byName.put(r.name(), new PublicRecord(r.name(), labels.recordLabel(r),
                    r.fields().stream().filter(types::inPublicApi).map(this::field).toList()));
        }
        return new PublicType(t.apiId(), labels.typeName(t), labels.typeDescription(t), t.titleField(), fields, byName);
    }

    /** One field of the schema, for a type or a record class alike. */
    private PublicField field(CmsFieldDescriptor f) {
        return new PublicField(f.name(), labels.fieldLabel(f), f.type().jsonName(), f.required(),
                FieldOptions.of(f, types, labels, optionSources, false));
    }

    /** A type that is unknown, or not served publicly, is a 404 as if it did not exist. */
    private CmsTypeDescriptor publicType(String apiId) {
        return types.find(apiId).filter(CmsTypeDescriptor::isPublic)
                .orElseThrow(() -> new CmsNotFoundException("Unknown content type " + apiId));
    }

    /**
     * The item as the public API answers it: its field values in the public shape, and its slug and publication date
     * when the type is {@code Publishable} (null otherwise).
     */
    private PublicEntry entry(LoadedItem item) {
        Publishable p = item.entity() instanceof Publishable pub ? pub : null;
        return new PublicEntry(item.entity().getId(), p == null ? null : p.getPublication().getSlug(),
                p == null ? null : p.getPublication().getPublishedAt(), item.entity().getUpdatedAt(),
                binder.read(item, ReadMode.PUBLIC));
    }

    /** The key as an id; one that is not a number throws the same 404 as an item that doesn't exist. */
    private static long parseId(String apiId, String key) {
        try {
            return Long.parseLong(key);
        } catch (NumberFormatException e) {
            throw notFound(apiId, key);
        }
    }

    /** The one 404 for every reason an item isn't shown (missing, draft, trashed), so that they can't be told apart. */
    private static CmsNotFoundException notFound(String apiId, String key) {
        return new CmsNotFoundException("No published " + apiId + " " + key);
    }

    /** Parses a whole-number parameter; absent means {@code fallback}. Values above int range count as huge. */
    private static int number(Map<String, String> params, String name, int fallback, int min,
            Map<String, String> errors) {
        String raw = params.get(name);
        if (raw == null) {
            return fallback;
        }
        try {
            long n = Long.parseLong(raw);
            if (n < min) {
                errors.put(name, name.equals("limit") ? "must be at least 1" : "must not be negative");
                return fallback;
            }
            return (int) Math.min(n, Integer.MAX_VALUE);
        } catch (NumberFormatException e) {
            errors.put(name, "must be a whole number");
            return fallback;
        }
    }
}
