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

    @PostMapping("/items")
    @ResponseStatus(HttpStatus.CREATED)
    public AdminItemResponse create(@PathVariable String apiId, @RequestBody ItemRequest body) {
        long id = items.create(apiId, body).entity().getId();
        return assembler.item(apiId, id);
    }

    @GetMapping("/items/{id}")
    public AdminItemResponse get(@PathVariable String apiId, @PathVariable long id) {
        return assembler.item(apiId, id);
    }

    @PutMapping("/items/{id}")
    public AdminItemResponse update(@PathVariable String apiId, @PathVariable long id, @RequestBody ItemRequest body) {
        items.update(apiId, id, body);
        return assembler.item(apiId, id);
    }

    @DeleteMapping("/items/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String apiId, @PathVariable long id,
            @RequestParam(defaultValue = "false") boolean permanent) {
        items.delete(apiId, id, permanent);
    }

    @PostMapping("/items/{id}/publish")
    public AdminItemResponse publish(@PathVariable String apiId, @PathVariable long id) {
        revisions.publish(apiId, id);
        return assembler.item(apiId, id);
    }

    @PostMapping("/items/{id}/unpublish")
    public AdminItemResponse unpublish(@PathVariable String apiId, @PathVariable long id) {
        revisions.unpublish(apiId, id);
        return assembler.item(apiId, id);
    }

    @PostMapping("/items/{id}/discard")
    public AdminItemResponse discard(@PathVariable String apiId, @PathVariable long id) {
        revisions.discard(apiId, id);
        return assembler.item(apiId, id);
    }

    @PostMapping("/items/{id}/restore")
    public AdminItemResponse restore(@PathVariable String apiId, @PathVariable long id) {
        items.restore(apiId, id);
        return assembler.item(apiId, id);
    }

    @PostMapping("/bulk")
    public BulkResult bulk(@PathVariable String apiId, @RequestBody BulkRequest body) {
        return bulk.run(apiId, body);
    }

    @GetMapping("/options")
    public List<LinkOption> options(@PathVariable String apiId, @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "" + OPTIONS_DEFAULT_LIMIT) int limit) {
        return assembler.options(types.get(apiId), q, limit);
    }
}
