package dev.aquilacms.cms.controller.publicapi;

import dev.aquilacms.cms.controller.dto.PublicType;
import dev.aquilacms.cms.items.PublicItemService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** The public schema of a content type, so a front end can draw its data without hard-coding the fields. */
@RestController
public class TypeController {

    private final PublicItemService service;

    public TypeController(PublicItemService service) {
        this.service = service;
    }

    /** The type's schema; 404 for a type that is unknown or that the public API does not serve. */
    @GetMapping("/cms/api/types/{apiId}")
    public PublicType get(@PathVariable String apiId) {
        return service.type(apiId);
    }
}
