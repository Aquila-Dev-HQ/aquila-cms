package dev.aquilacms.cms.controller.admin;

import dev.aquilacms.cms.content.Publishable;
import dev.aquilacms.cms.content.SoftDeletable;
import dev.aquilacms.cms.controller.dto.AdminItemResponse;
import dev.aquilacms.cms.controller.dto.AdminItemResponse.PublicationView;
import dev.aquilacms.cms.controller.dto.ItemListResponse;
import dev.aquilacms.cms.controller.dto.LinkOption;
import dev.aquilacms.cms.items.Audience;
import dev.aquilacms.cms.items.ItemBinder;
import dev.aquilacms.cms.items.ItemPage;
import dev.aquilacms.cms.items.ItemQuery;
import dev.aquilacms.cms.items.ItemSearch;
import dev.aquilacms.cms.items.LoadedItem;
import dev.aquilacms.cms.items.RevisionService;
import dev.aquilacms.cms.items.StatusFilter;
import dev.aquilacms.cms.items.values.ReadMode;
import dev.aquilacms.cms.model.RevisionState;
import dev.aquilacms.cms.repository.CmsRevisionRepository;
import dev.aquilacms.cms.types.CmsTypeDescriptor;
import dev.aquilacms.cms.types.CmsTypeRegistry;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.transaction.annotation.Transactional;

/**
 * Turns items into the JSON the admin app shows. Every method here is one <em>read-only transaction</em>, and every
 * response is built inside it.
 *
 * <p>Why: the working copy of an item with a pending revision is a detached entity, and a link field such as
 * {@code author} is a lazy {@code @ManyToOne}: Hibernate only fetches it when something touches it, which needs an
 * open session. Reading it from a controller after the service returned would work only if Spring Boot's
 * {@code spring.jpa.open-in-view} keeps the session open for the whole request. The CMS is a library and a host may
 * switch that setting off, so nothing relies on it: callers pass an id, and this bean re-loads the item and reads
 * it in its own transaction.
 */
@Transactional(readOnly = true)
public class AdminItemAssembler {

    private final CmsTypeRegistry types;
    private final RevisionService revisions;
    private final CmsRevisionRepository revisionRows;
    private final ItemSearch search;
    private final ItemBinder binder;

    public AdminItemAssembler(CmsTypeRegistry types, RevisionService revisions, CmsRevisionRepository revisionRows,
            ItemSearch search, ItemBinder binder) {
        this.types = types;
        this.revisions = revisions;
        this.revisionRows = revisionRows;
        this.search = search;
        this.binder = binder;
    }

    /** The item's working copy (404 when it does not exist). Call it after the mutating service call has returned. */
    public AdminItemResponse item(String apiId, long id) {
        CmsTypeDescriptor t = types.get(apiId);
        LoadedItem working = revisions.workingCopy(t, id);
        return assemble(working, !pendingIds(t, List.of(id)).isEmpty());
    }

    /**
     * One page of a search. Rows carry the live data (search, sort and filter run on the live columns), with
     * {@code hasPendingRevision} marking the ones with an edit waiting; only {@link #item} and the mutation
     * responses show the working copy.
     */
    public ItemListResponse list(CmsTypeDescriptor t, ItemQuery query) {
        ItemPage page = search.search(t, query, Audience.ADMIN);
        Set<Long> pending = pendingIds(t, page.items().stream().map(i -> i.entity().getId()).toList());
        List<AdminItemResponse> items = page.items().stream()
                .map(i -> assemble(i, pending.contains(i.entity().getId()))).toList();
        return new ItemListResponse(items, page.total());
    }

    /** Link picker entries: not trashed, sorted by title, matching the search text. */
    public List<LinkOption> options(CmsTypeDescriptor t, String q, int limit) {
        ItemQuery query = new ItemQuery(q, StatusFilter.ANY, Map.of(), t.titleField(), 0, limit);
        return search.search(t, query, Audience.ADMIN).items().stream()
                .map(i -> new LinkOption(i.entity().getId(), binder.title(i))).toList();
    }

    /** Which of these ids have a pending revision, found with one query for all of them. */
    private Set<Long> pendingIds(CmsTypeDescriptor t, List<Long> ids) {
        if (ids.isEmpty()) {
            return Set.of();
        }
        return new HashSet<>(revisionRows.findEntityIdsWithState(t.apiId(), RevisionState.PENDING, ids));
    }

    /**
     * Builds the response for one loaded item, reading every field (lazy links included) inside the open transaction.
     */
    private AdminItemResponse assemble(LoadedItem item, boolean hasPending) {
        PublicationView publication = null;
        if (item.entity() instanceof Publishable p) {
            publication = new PublicationView(p.getPublication().getSlug(), p.getPublication().getStatus().name(),
                    p.getPublication().getPublishedAt());
        }
        // isTrashed(), never getSoftDeletion().getDeletedAt(): an all-null embeddable loads as null.
        boolean trashed = item.entity() instanceof SoftDeletable s && s.isTrashed();
        return new AdminItemResponse(item.entity().getId(), item.type().apiId(), binder.title(item),
                binder.read(item, ReadMode.ADMIN), publication, hasPending, trashed,
                item.entity().getCreatedAt(), item.entity().getUpdatedAt());
    }
}
