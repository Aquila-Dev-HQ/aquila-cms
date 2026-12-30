package dev.aquilacms.cms.controller.publicapi;

import dev.aquilacms.cms.controller.dto.EntryPage;
import dev.aquilacms.cms.controller.dto.PublicEntry;
import dev.aquilacms.cms.items.PublicItemService;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Public, read-only access to published items. Drafts and trashed items are never reachable from here. */
@RestController
public class ContentController {

    private final PublicItemService service;

    public ContentController(PublicItemService service) {
        this.service = service;
    }

    // @RequestParam Map<String,String> collects ALL query parameters, because filter names are the
    // entity's field names and so are not known at compile time.
    /**
     * One page of the type's published items. {@code limit}, {@code offset} and {@code sort} page and order; every
     * other parameter filters on the field of that name. 404 for a type the public API does not serve.
     */
    @GetMapping("/cms/api/content/{apiId}")
    public EntryPage list(@PathVariable String apiId, @RequestParam Map<String, String> params) {
        return service.list(apiId, params);
    }

    /** One published item: {@code key} is the slug for a publishable type, the id for any other. 404 when not found. */
    @GetMapping("/cms/api/content/{apiId}/{key}")
    public PublicEntry get(@PathVariable String apiId, @PathVariable String key) {
        return service.get(apiId, key);
    }
}
