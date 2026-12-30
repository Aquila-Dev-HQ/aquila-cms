package dev.aquilacms.cms.items;

import dev.aquilacms.cms.controller.dto.BulkRequest;
import dev.aquilacms.cms.controller.dto.BulkResult;
import dev.aquilacms.cms.controller.dto.BulkResult.Failure;
import dev.aquilacms.cms.service.CmsConflictException;
import dev.aquilacms.cms.service.CmsNotFoundException;
import dev.aquilacms.cms.service.CmsValidationException;
import dev.aquilacms.cms.types.CmsFieldDescriptor;
import dev.aquilacms.cms.types.CmsLabels;
import dev.aquilacms.cms.types.CmsTypeDescriptor;
import dev.aquilacms.cms.types.CmsTypeRegistry;
import jakarta.validation.ConstraintViolationException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.LongConsumer;
import org.springframework.transaction.TransactionSystemException;

/**
 * Runs one list action over several items, reporting each item on its own: one bad item never stops the others.
 *
 * <p>Deliberately <b>not</b> {@code @Transactional}. It calls the transactional {@link ItemService} and
 * {@link RevisionService} once per id, so each item is its own transaction. When one throws, that item's transaction
 * has already rolled back, so catching the exception here is safe. Catching it inside a transaction that then commits
 * would not be: Spring marks such a transaction rollback-only, and the commit fails.
 */
public class BulkService {

    private final CmsTypeRegistry types;
    private final ItemService items;
    private final RevisionService revisions;
    private final ItemBinder binder;
    private final CmsLabels labels;

    public BulkService(CmsTypeRegistry types, ItemService items, RevisionService revisions, ItemBinder binder,
            CmsLabels labels) {
        this.types = types;
        this.items = items;
        this.revisions = revisions;
        this.binder = binder;
        this.labels = labels;
    }

    /**
     * Runs the request's action on each of its ids, in the order given; a repeated id runs once and a null one is
     * skipped. An item that fails (invalid, in use, not found) is listed in the result with its title and reason,
     * and the rest still run. An unknown type is a 404 and a missing or unknown action or id list a 400, before
     * anything runs.
     */
    public BulkResult run(String apiId, BulkRequest req) {
        CmsTypeDescriptor t = types.get(apiId);
        LongConsumer action = actionFor(apiId, req.action());
        if (req.ids() == null) {
            throw new CmsValidationException(Map.of("ids", "must be a list of ids"));
        }
        List<Long> succeeded = new ArrayList<>();
        List<Failure> failed = new ArrayList<>();
        Set<Long> ids = new LinkedHashSet<>(req.ids());
        for (Long id : ids) {
            if (id == null) {
                continue;
            }
            // Read the title first: after a permanent delete there would be nothing left to read.
            String title = titleOf(t, id);
            try {
                action.accept(id);
                succeeded.add(id);
            } catch (CmsValidationException e) {
                failed.add(new Failure(id, title, firstError(t, e)));
            } catch (TransactionSystemException e) {
                // Backstop: Hibernate's own commit-time Bean Validation rejected the row (the transaction rolled back).
                if (e.getMostSpecificCause() instanceof ConstraintViolationException cve) {
                    Map<String, String> errors = new LinkedHashMap<>();
                    cve.getConstraintViolations().forEach(v -> errors.putIfAbsent(v.getPropertyPath().toString(), v.getMessage()));
                    failed.add(new Failure(id, title, firstError(t, new CmsValidationException(errors))));
                } else {
                    throw e;
                }
            } catch (CmsConflictException | CmsNotFoundException e) {
                failed.add(new Failure(id, title, e instanceof CmsNotFoundException ? "not found" : e.getMessage()));
            }
        }
        return new BulkResult(succeeded, failed);
    }

    /** The service call that the action name stands for, taking an item id; a 400 when it is missing or unknown. */
    private LongConsumer actionFor(String apiId, String action) {
        if (action == null) {
            throw new CmsValidationException(Map.of("action", "is required"));
        }
        return switch (action) {
            case "publish" -> id -> revisions.publish(apiId, id);
            case "delete" -> id -> items.delete(apiId, id, false);
            case "restore" -> id -> items.restore(apiId, id);
            case "deletePermanently" -> id -> items.delete(apiId, id, true);
            default -> throw new CmsValidationException(
                    Map.of("action", "must be one of publish, delete, restore, deletePermanently"));
        };
    }

    /** The title, or null when there is no such item of this type (another type's id is "not found" too). */
    private String titleOf(CmsTypeDescriptor t, long id) {
        try {
            return binder.title(items.load(t, id));
        } catch (CmsNotFoundException e) {
            return null;
        }
    }

    /**
     * "Title: must not be blank" for the first error. The errors come as an unordered map, so "first" is the first in
     * the type's field order (the order of the form), then any other key (such as the slug) alphabetically.
     */
    private String firstError(CmsTypeDescriptor t, CmsValidationException e) {
        Map<String, String> errors = e.getErrors();
        Map<String, String> ordered = new LinkedHashMap<>();
        for (CmsFieldDescriptor f : t.fields()) {
            if (errors.containsKey(f.name())) {
                ordered.put(labels.fieldLabel(f), errors.get(f.name()));
            }
        }
        errors.keySet().stream().sorted().filter(k -> t.field(k).isEmpty())
                .forEach(k -> ordered.put(labels.capabilityLabel(k.equals("slug") ? "Publication.slug" : k), errors.get(k)));
        return ordered.entrySet().stream().findFirst().map(en -> en.getKey() + ": " + en.getValue()).orElse("invalid");
    }
}
