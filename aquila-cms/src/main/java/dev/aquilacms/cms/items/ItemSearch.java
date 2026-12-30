package dev.aquilacms.cms.items;

import dev.aquilacms.cms.items.values.FieldConverters;
import dev.aquilacms.cms.service.CmsValidationException;
import dev.aquilacms.cms.types.CmsTypeDescriptor;
import dev.aquilacms.cms.types.CmsTypeRegistry;
import dev.aquilacms.core.Model;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.data.domain.Page;
import org.springframework.transaction.annotation.Transactional;

/**
 * Search, filter, sort and page items of any content type, in the database. The admin list and the public API both
 * come through here, so they answer the same questions the same way.
 *
 * <p>{@code @Transactional(readOnly = true)} opens one read-only transaction per call: the rows, the count and the
 * extension rows are read together. When the caller already has a transaction it joins that one instead:
 * {@code AdminItemAssembler} and {@code PublicItemService} build the whole response inside their own, which is
 * where lazy relations get loaded.
 */
@Transactional(readOnly = true)
public class ItemSearch {

    /** The largest page either audience can ask for; a higher {@code limit} is capped to this. */
    public static final int MAX_LIMIT = 100;
    private static final int PUBLIC_DEFAULT_LIMIT = 20;
    private static final int ADMIN_DEFAULT_LIMIT = 25;

    private final ItemRepositories repositories;
    private final ItemStore store;
    private final FieldConverters converters;
    private final CmsTypeRegistry types;

    public ItemSearch(ItemRepositories repositories, ItemStore store, FieldConverters converters,
            CmsTypeRegistry types) {
        this.repositories = repositories;
        this.store = store;
        this.converters = converters;
        this.types = types;
        // Spring creates this singleton while the application starts, so a bad @CmsType(defaultSort) fails startup
        // here, with the type and key named, as the scanner's checks do. It needs every type (a link sorts by its
        // target's title), which is why it runs once the registry is complete rather than in the scanner.
        types.all().forEach(t -> ItemSpecifications.checkDefaultSort(t, types));
    }

    /** The page size to use when the request gave none. */
    public static int defaultLimit(Audience a) {
        return a == Audience.PUBLIC ? PUBLIC_DEFAULT_LIMIT : ADMIN_DEFAULT_LIMIT;
    }

    /**
     * One page of the type's items that the audience may see and the query asks for, with the total number of
     * matches. Everything wrong with the query (limit, offset, status, an unknown filter or sort key, a filter value
     * that doesn't parse) is reported together in one {@link CmsValidationException}, before any SQL runs.
     */
    public ItemPage search(CmsTypeDescriptor t, ItemQuery q, Audience a) {
        // Messages ported from the old public ContentController.
        Map<String, String> errors = new LinkedHashMap<>();
        if (q.limit() < 1) {
            errors.put("limit", "must be at least 1");
        }
        if (q.offset() < 0) {
            errors.put("offset", "must not be negative");
        }
        org.springframework.data.jpa.domain.Specification<Model> spec = null;
        try {
            spec = ItemSpecifications.build(t, q, a, converters, types);
        } catch (CmsValidationException e) {
            errors.putAll(e.getErrors());
        }
        if (!errors.isEmpty()) {
            throw new CmsValidationException(errors);
        }
        // A limit above the maximum is not an error: it is quietly capped (as the old public API did).
        int limit = Math.min(q.limit(), MAX_LIMIT);
        // Spring Data casts the offset to int; an absurd offset just means "past the end".
        long offset = Math.min(q.offset(), Integer.MAX_VALUE);
        // findAll(spec, page) runs the page query and, when the page can't tell the total by itself, the count with
        // the same specification.
        Page<Model> page = repositories.forType(t).findAll(spec, new OffsetPageable(offset, limit));
        return new ItemPage(store.wrapAll(t, page.getContent()), page.getTotalElements());
    }
}
