package dev.aquilacms.cms.controller.admin;

import dev.aquilacms.cms.controller.dto.AdminItemResponse;
import dev.aquilacms.cms.controller.dto.BulkRequest;
import dev.aquilacms.cms.controller.dto.BulkResult;
import dev.aquilacms.cms.controller.dto.ItemListResponse;
import dev.aquilacms.cms.controller.dto.ItemRequest;
import dev.aquilacms.cms.controller.dto.LinkOption;
import dev.aquilacms.cms.items.BulkService;
import dev.aquilacms.cms.items.ItemQuery;
import dev.aquilacms.cms.items.ItemSearch;
import dev.aquilacms.cms.items.ItemService;
import dev.aquilacms.cms.items.Audience;
import dev.aquilacms.cms.items.RevisionService;
import dev.aquilacms.cms.items.StatusFilter;
import dev.aquilacms.cms.types.CmsTypeRegistry;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * The admin item API for every content type: one controller, with the type's {@code apiId} as a variable in the path,
 * so a new type needs no controller of its own. Login and CSRF are enforced earlier by the security filter chain.
 *
 * <p>Each action calls a service method, which is its own transaction and commits when it returns; the response is
 * then built by {@link AdminItemAssembler} from the id, in a transaction of its own (see there for why).
 */
@RestController
@RequestMapping("/cms/api/admin/types/{apiId}")
public class ItemAdminController {

    /** Query parameters with a meaning of their own; every other parameter is a filter on a field of that name. */
    private static final Set<String> RESERVED = Set.of("q", "status", "sort", "offset", "limit");
    // How many link picker entries to answer when the request gives no limit.
    private static final int OPTIONS_DEFAULT_LIMIT = 20;

    private final CmsTypeRegistry types;
    private final ItemService items;
    private final RevisionService revisions;
    private final BulkService bulk;
    private final AdminItemAssembler assembler;

    public ItemAdminController(CmsTypeRegistry types, ItemService items, RevisionService revisions, BulkService bulk,
            AdminItemAssembler assembler) {
        this.types = types;
        this.items = items;
        this.revisions = revisions;
        this.bulk = bulk;
        this.assembler = assembler;
    }

    // Spring turns ?status=PUBLISHED into the enum, and an unknown value into a 400 problem by itself. A Map
    // parameter receives every query parameter; the named ones are removed.
    /**
     * GET /items: one page of the type's list. {@code q} searches, {@code status} and the field filters narrow,
     * {@code sort}, {@code offset} and {@code limit} order and page; a bad value is a 400 problem.
     */
    @GetMapping("/items")
    public ItemListResponse list(@PathVariable String apiId, @RequestParam(required = false) String q,
            @RequestParam(required = false) StatusFilter status, @RequestParam(required = false) String sort,
            @RequestParam(defaultValue = "0") long offset, @RequestParam(required = false) Integer limit,
            @RequestParam Map<String, String> params) {
        Map<String, String> filters = new LinkedHashMap<>(params);
        filters.keySet().removeAll(RESERVED);
        int pageSize = limit != null ? limit : ItemSearch.defaultLimit(Audience.ADMIN);
        return assembler.list(types.get(apiId), new ItemQuery(q, status, filters, sort, offset, pageSize));
    }

    /** POST /items: creates an item from the form and answers 201 with it; 400 with field errors when it is invalid. */
    @PostMapping("/items")
    @ResponseStatus(HttpStatus.CREATED)
    public AdminItemResponse create(@PathVariable String apiId, @RequestBody ItemRequest body) {
        long id = items.create(apiId, body).entity().getId();
        return assembler.item(apiId, id);
    }

    /** GET /items/{id}: the item's working copy, which is what the edit form shows. */
    @GetMapping("/items/{id}")
    public AdminItemResponse get(@PathVariable String apiId, @PathVariable long id) {
        return assembler.item(apiId, id);
    }

    /**
     * PUT /items/{id}: saves the form. A published item is not changed by this: the edit is kept as its pending
     * revision until it is published.
     */
    @PutMapping("/items/{id}")
    public AdminItemResponse update(@PathVariable String apiId, @PathVariable long id, @RequestBody ItemRequest body) {
        items.update(apiId, id, body);
        return assembler.item(apiId, id);
    }

    /**
     * DELETE /items/{id}: moves the item to the trash; {@code ?permanent=true} deletes a trashed item for good. A type
     * without a trash is deleted for good either way. Answers 204, or 409 when the delete is refused (not in the trash
     * yet, or something still refers to the item).
     */
    @DeleteMapping("/items/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String apiId, @PathVariable long id,
            @RequestParam(defaultValue = "false") boolean permanent) {
        items.delete(apiId, id, permanent);
    }

    /**
     * POST /items/{id}/publish: applies the pending revision, if there is one, and makes the item public. 400 when the
     * item is invalid, 409 for a type that cannot be published.
     */
    @PostMapping("/items/{id}/publish")
    public AdminItemResponse publish(@PathVariable String apiId, @PathVariable long id) {
        revisions.publish(apiId, id);
        return assembler.item(apiId, id);
    }

    /** POST /items/{id}/unpublish: takes the item back to a draft; a pending revision is applied to it first. */
    @PostMapping("/items/{id}/unpublish")
    public AdminItemResponse unpublish(@PathVariable String apiId, @PathVariable long id) {
        revisions.unpublish(apiId, id);
        return assembler.item(apiId, id);
    }

    /**
     * POST /items/{id}/discard: drops the pending revision and leaves the live item as it is. 409 when there is none.
     */
    @PostMapping("/items/{id}/discard")
    public AdminItemResponse discard(@PathVariable String apiId, @PathVariable long id) {
        revisions.discard(apiId, id);
        return assembler.item(apiId, id);
    }

    /** POST /items/{id}/restore: takes the item out of the trash. An item that is not in the trash is left as it is. */
    @PostMapping("/items/{id}/restore")
    public AdminItemResponse restore(@PathVariable String apiId, @PathVariable long id) {
        items.restore(apiId, id);
        return assembler.item(apiId, id);
    }

    /**
     * POST /bulk: one action over several items. An item that fails does not fail the request: the answer lists the
     * ids that worked and, for each of the others, the reason.
     */
    @PostMapping("/bulk")
    public BulkResult bulk(@PathVariable String apiId, @RequestBody BulkRequest body) {
        return bulk.run(apiId, body);
    }

    /** GET /options: the items of this type that a link picker offers, narrowed by the search text {@code q}. */
    @GetMapping("/options")
    public List<LinkOption> options(@PathVariable String apiId, @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "" + OPTIONS_DEFAULT_LIMIT) int limit) {
        return assembler.options(types.get(apiId), q, limit);
    }
}
