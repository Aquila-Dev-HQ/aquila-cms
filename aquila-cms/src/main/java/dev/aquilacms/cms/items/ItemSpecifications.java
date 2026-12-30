package dev.aquilacms.cms.items;

import dev.aquilacms.cms.content.CmsFieldType;
import dev.aquilacms.cms.content.PublicationStatus;
import dev.aquilacms.cms.content.SoftDeletable;
import dev.aquilacms.cms.items.values.FieldConverters;
import dev.aquilacms.cms.items.values.FieldValueException;
import dev.aquilacms.cms.service.CmsValidationException;
import dev.aquilacms.cms.types.CmsFieldDescriptor;
import dev.aquilacms.cms.types.CmsTypeDescriptor;
import dev.aquilacms.cms.types.CmsTypeRegistry;
import dev.aquilacms.core.AquilaStartupException;
import dev.aquilacms.core.ExtensionInfo;
import dev.aquilacms.core.Model;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.From;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Order;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.jpa.domain.Specification;

/**
 * Turns an {@link ItemQuery} into one Spring Data {@link Specification}: a reusable WHERE clause (plus ORDER BY) that
 * {@code SimpleJpaRepository.findAll(spec, page)} and {@code count(spec)} both apply, so the rows and the total always
 * agree.
 *
 * <p>The JPA Criteria API builds a query as Java objects instead of a string, so the conditions can be put together at
 * run time from whatever the request asks for. {@code root} is the table being queried, {@code cb} (CriteriaBuilder)
 * makes the conditions, and {@code root.get("name")} is a column. A joined table is {@code root.join(...)}; "does a
 * matching row exist in another table" is an {@code exists} subquery. Everything is validated while the specification
 * is built, so a bad request fails with a 400 before any SQL runs.
 */
public final class ItemSpecifications {

    private static final Logger log = LoggerFactory.getLogger(ItemSpecifications.class);

    private ItemSpecifications() {}

    /** A filter whose value is already parsed into the field's Java type. */
    private record Filter(CmsFieldDescriptor field, Object value) {}

    /** One sort key; {@code field} is null for a built-in column such as {@code updatedAt}. */
    private record SortKey(String key, boolean descending, CmsFieldDescriptor field) {}

    /**
     * The specification for one list request: the rows the audience may see, narrowed by the search text (admin only)
     * and the filters, in the requested or default order. The status, every filter and every sort key are checked
     * here, before the specification is returned, and all problems are thrown together as one
     * {@link CmsValidationException}. Paging is not part of it: the caller passes that to the repository.
     */
    public static Specification<Model> build(CmsTypeDescriptor t, ItemQuery q, Audience a, FieldConverters converters,
            CmsTypeRegistry types) {
        Map<String, String> errors = new LinkedHashMap<>();
        StatusFilter status = q.status() == null ? StatusFilter.ANY : q.status();
        if (a == Audience.ADMIN) {
            if (status == StatusFilter.TRASHED && !t.softDeletable()) {
                errors.put("status", "this type has no trash");
            } else if ((status == StatusFilter.DRAFT || status == StatusFilter.PUBLISHED) && !t.publishable()) {
                errors.put("status", "this type has no draft stage");
            }
        }
        List<Filter> filters = parseFilters(t, q.filters(), a, converters, types, errors);
        List<SortKey> sort = parseSort(t, q.sort(), a, types, errors);
        if (!errors.isEmpty()) {
            throw new CmsValidationException(errors);
        }
        String search = a == Audience.ADMIN && q.q() != null && !q.q().isBlank() ? q.q().trim() : null;

        return (root, query, cb) -> {
            List<Predicate> where = new ArrayList<>();
            visibility(t, a, status, root, cb, where);
            if (search != null) {
                where.add(search(t, search, root, query, cb));
            }
            for (Filter f : filters) {
                where.add(onField(t, f.field(), root, query, cb, from -> filterPredicate(f, from, cb)));
            }
            // Spring runs the same specification for the count query (result type Long); ordering a count is
            // pointless and some databases reject it, so only the row query gets an ORDER BY.
            if (!Long.class.equals(query.getResultType())) {
                query.orderBy(orderBy(t, sort, root, cb, types));
            }
            return cb.and(where.toArray(Predicate[]::new));
        };
    }

    // ---- visibility: who may see which rows -------------------------------------------------------------------

    /**
     * Adds the conditions that hide rows from the audience. Trashed rows are left out, unless the admin asks for the
     * trash, which then shows only those (whatever their status). The public sees published rows only; the admin sees
     * every status unless the filter names one. A type without a trash or a draft stage gets no such condition.
     */
    private static void visibility(CmsTypeDescriptor t, Audience a, StatusFilter status, Root<Model> root,
            CriteriaBuilder cb, List<Predicate> where) {
        boolean trashedOnly = a == Audience.ADMIN && status == StatusFilter.TRASHED;
        if (t.softDeletable()) {
            // root.get("softDeletion").get("deletedAt"): the embedded object's column, like a nested attribute path.
            where.add(trashedOnly ? cb.isNotNull(root.get("softDeletion").get("deletedAt"))
                    : SoftDeletable.<Model>notTrashed().toPredicate(root, null, cb));
        }
        if (t.publishable()) {
            PublicationStatus wanted = a == Audience.PUBLIC ? PublicationStatus.PUBLISHED
                    : status == StatusFilter.PUBLISHED ? PublicationStatus.PUBLISHED
                    : status == StatusFilter.DRAFT ? PublicationStatus.DRAFT : null;
            if (wanted != null && !trashedOnly) {
                where.add(cb.equal(root.get("publication").get("status"), wanted));
            }
        }
    }

    // ---- search box --------------------------------------------------------------------------------------------

    /** Case-insensitive "contains" over the title and every searchable text field, OR-ed together. */
    private static Predicate search(CmsTypeDescriptor t, String text, Root<Model> root,
            jakarta.persistence.criteria.CommonAbstractCriteria query, CriteriaBuilder cb) {
        // Escape LIKE's wildcards so a search for "100%" means those characters, not "anything".
        String pattern = "%" + text.toLowerCase().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        List<Predicate> any = new ArrayList<>();
        for (CmsFieldDescriptor f : t.fields()) {
            boolean searched = f.title() || f.searchable();
            if (searched && f.javaType() == String.class) {
                any.add(onField(t, f, root, query, cb,
                        from -> cb.like(cb.lower(from.get(f.name()).as(String.class)), pattern, '\\')));
            }
        }
        return any.isEmpty() ? cb.disjunction() : cb.or(any.toArray(Predicate[]::new));
    }

    // ---- filters -----------------------------------------------------------------------------------------------

    /**
     * The public audience may only filter on fields the public API shows ({@link CmsTypeRegistry#inPublicApi}); any
     * other key is answered exactly like a field that doesn't exist, so the hidden field doesn't leak.
     */
    private static List<Filter> parseFilters(CmsTypeDescriptor t, Map<String, String> raw, Audience a,
            FieldConverters converters, CmsTypeRegistry types, Map<String, String> errors) {
        List<Filter> out = new ArrayList<>();
        if (raw == null) {
            return out;
        }
        raw.forEach((key, value) -> {
            CmsFieldDescriptor f = visibleField(t, key, a, types);
            if (f == null || !(f.isSimple() || f.type() == CmsFieldType.TAGS)) {
                errors.put(key, "unknown filter");
                return;
            }
            try {
                Object parsed = parseValue(f, value, converters);
                if (parsed == null) {
                    throw new FieldValueException("empty");
                }
                out.add(new Filter(f, parsed));
            } catch (FieldValueException | NumberFormatException e) {
                errors.put(key, "invalid value");
            }
        });
        return out;
    }

    /**
     * The query-string text as the field's Java value, using the same converter the edit form uses (so "2026-12-23"
     * means the same date everywhere). Converters expect JSON shapes, so the text is first turned into that shape: a
     * boolean from "true"/"false", a link as the target's id (checked against the table by the query itself, so a
     * trashed or missing target just matches nothing). The simple converters used here never touch the write
     * context, hence {@code null}.
     */
    private static Object parseValue(CmsFieldDescriptor f, String text, FieldConverters converters) {
        return switch (f.type()) {
            case BOOLEAN -> switch (text) {
                case "true" -> Boolean.TRUE;
                case "false" -> Boolean.FALSE;
                default -> throw new FieldValueException("must be true or false");
            };
            case LINK -> {
                long id = Long.parseLong(text.trim());
                if (id < 1) {
                    throw new FieldValueException("must be an item id");
                }
                yield id;
            }
            case TAGS -> text.isBlank() ? null : text.trim();
            default -> converters.get(f.type()).write(text, f, null);
        };
    }

    /** One filter as a condition on {@code from}, the table that holds the field: equality, or membership for tags. */
    private static Predicate filterPredicate(Filter f, From<?, ?> from, CriteriaBuilder cb) {
        String name = f.field().name();
        return switch (f.field().type()) {
            // "id of the linked row", read from the foreign key column without joining the target table.
            case LINK -> cb.equal(from.get(name).get("id"), f.value());
            // "member of" becomes an exists over the tags table.
            case TAGS -> cb.isMember((String) f.value(), from.<List<String>>get(name));
            default -> cb.equal(from.get(name), f.value());
        };
    }

    /**
     * Applies {@code condition} to the table that holds the field. For the entity's own field that is the root; for an
     * extension field it is an {@code exists} subquery over the extension table, correlated by id (extension rows
     * share the owner's id), so an item without an extension row simply doesn't match.
     */
    private static Predicate onField(CmsTypeDescriptor t, CmsFieldDescriptor f, Root<Model> root,
            jakarta.persistence.criteria.CommonAbstractCriteria query, CriteriaBuilder cb,
            java.util.function.Function<From<?, ?>, Predicate> condition) {
        if (!isExtensionField(t, f)) {
            return condition.apply(root);
        }
        Subquery<Integer> sub = query.subquery(Integer.class);
        Root<? extends Model> ext = sub.from(f.owner().asSubclass(Model.class));
        sub.select(cb.literal(1)).where(cb.equal(ext.get("id"), root.get("id")), condition.apply(ext));
        return cb.exists(sub);
    }

    /** Whether the field is declared by one of the type's extensions, and so lives in another table. */
    private static boolean isExtensionField(CmsTypeDescriptor t, CmsFieldDescriptor f) {
        return t.extensions().stream().map(ExtensionInfo::extensionClass).anyMatch(c -> c == f.owner());
    }

    // ---- sorting -----------------------------------------------------------------------------------------------

    /**
     * Checks a type's {@code @CmsType(defaultSort)} with the same parser a request's {@code sort} goes through, so a
     * key that can't be sorted on stops startup instead of making every list of the type a 400.
     *
     * <p>A public type whose default names a field the public API doesn't show (a link to a type it doesn't serve)
     * still starts: public lists leave that key out (see {@link #defaultSort}). That is legitimate, but it means the
     * public order differs from the admin's, so it is logged once as a WARN.
     */
    public static void checkDefaultSort(CmsTypeDescriptor t, CmsTypeRegistry types) {
        if (t.defaultSort() == null || t.defaultSort().isBlank()) {
            return;
        }
        Map<String, String> errors = new LinkedHashMap<>();
        parseSort(t, t.defaultSort(), Audience.ADMIN, types, errors);
        if (!errors.isEmpty()) {
            throw new AquilaStartupException(t.entityClass().getName() + ": @CmsType(defaultSort = \"" + t.defaultSort()
                    + "\") " + errors.get("sort") + "; use a simple @CmsField, a link whose target has a title, "
                    + "createdAt or updatedAt, and on a Publishable type slug or publishedAt");
        }
        List<String> hidden = sortParts(t.defaultSort()).stream()
                .filter(part -> !publiclySortable(t, part, types)).map(ItemSpecifications::bareKey).toList();
        if (t.isPublic() && !hidden.isEmpty()) {
            String keys = String.join(", ", hidden.stream().map(k -> "'" + k + "'").toList());
            log.warn("{}: default sort {} {} left out of public lists because the {} not in the public API",
                    t.entityClass().getName(), hidden.size() == 1 ? "key " + keys : "keys " + keys,
                    hidden.size() == 1 ? "is" : "are", hidden.size() == 1 ? "field is" : "fields are");
        }
    }

    /**
     * A public request may only sort on fields the public API shows ({@link CmsTypeRegistry#inPublicApi}); any other
     * key is a 400 like an unknown one. Without a requested sort the type's default applies ({@link #defaultSort}).
     */
    private static List<SortKey> parseSort(CmsTypeDescriptor t, String raw, Audience a, CmsTypeRegistry types,
            Map<String, String> errors) {
        String spec = raw != null && !raw.isBlank() ? raw : defaultSort(t, a, types);
        List<SortKey> out = new ArrayList<>();
        for (String part : sortParts(spec)) {
            boolean desc = part.startsWith("-");
            String key = bareKey(part);
            CmsFieldDescriptor f = visibleField(t, key, a, types);
            boolean builtIn = key.equals("createdAt") || key.equals("updatedAt")
                    || t.publishable() && (key.equals("slug") || key.equals("publishedAt"));
            boolean sortableLink = f != null && f.type() == CmsFieldType.LINK && linkTitle(types, f) != null;
            boolean sortableField = f != null && f.isSimple() && (f.type() != CmsFieldType.LINK || sortableLink);
            if (f != null && sortableField) {
                out.add(new SortKey(key, desc, f));
            } else if (f == null && builtIn) {
                out.add(new SortKey(key, desc, null));
            } else {
                errors.put("sort", "cannot sort by '" + key + "'");
            }
        }
        return out;
    }

    /**
     * The sort to use when the request gives none: the type's {@code @CmsType(defaultSort)}, else newest published
     * first (public lists of a {@code Publishable} type) or newest edit first. The admin gets the whole default; a
     * public list leaves out the keys naming a field the public API doesn't show, so its order reveals nothing about
     * such a field, and falls back as if there were no default when no key is left.
     */
    private static String defaultSort(CmsTypeDescriptor t, Audience a, CmsTypeRegistry types) {
        String fallback = a == Audience.PUBLIC && t.publishable() ? "-publishedAt" : "-updatedAt";
        if (t.defaultSort() == null || t.defaultSort().isBlank()) {
            return fallback;
        }
        if (a == Audience.ADMIN) {
            return t.defaultSort();
        }
        List<String> kept = sortParts(t.defaultSort()).stream().filter(part -> publiclySortable(t, part, types))
                .toList();
        return kept.isEmpty() ? fallback : String.join(",", kept);
    }

    /** The comma-separated keys of a sort, trimmed, each with its "-" if it has one. */
    private static List<String> sortParts(String spec) {
        return Arrays.stream(spec.split(",")).map(String::trim).toList();
    }

    /** A sort key without its "-". */
    private static String bareKey(String part) {
        return part.startsWith("-") ? part.substring(1) : part;
    }

    /** False for a key naming a field that the public API doesn't show; built-in columns and unknown keys pass. */
    private static boolean publiclySortable(CmsTypeDescriptor t, String part, CmsTypeRegistry types) {
        return t.field(bareKey(part)).map(types::inPublicApi).orElse(true);
    }

    /** The field named {@code key}, or null when there is none or the audience can't see it. */
    private static CmsFieldDescriptor visibleField(CmsTypeDescriptor t, String key, Audience a, CmsTypeRegistry types) {
        CmsFieldDescriptor f = t.field(key).orElse(null);
        return f != null && a == Audience.PUBLIC && !types.inPublicApi(f) ? null : f;
    }

    /** The name of the title field of a link's target type, or null when the target is unmanaged or has no title. */
    private static String linkTitle(CmsTypeRegistry types, CmsFieldDescriptor link) {
        return types.forClass(link.linkTarget()).map(CmsTypeDescriptor::titleField).orElse(null);
    }

    /**
     * The ORDER BY for the parsed sort keys, with the id (descending) always added as the last key. Extension
     * tables are joined as needed, once each however many keys use them.
     */
    private static List<Order> orderBy(CmsTypeDescriptor t, List<SortKey> keys, Root<Model> root, CriteriaBuilder cb,
            CmsTypeRegistry types) {
        List<Order> out = new ArrayList<>();
        Map<Class<?>, From<?, ?>> extensionJoins = new LinkedHashMap<>();
        for (SortKey k : keys) {
            Expression<?> e = k.field() == null ? builtIn(k.key(), root) : fieldExpression(t, k.field(), root, cb, types, extensionJoins);
            out.add(k.descending() ? cb.desc(e) : cb.asc(e));
        }
        // Equal values would otherwise come back in an unspecified order, and paging would repeat or skip rows.
        out.add(cb.desc(root.get("id")));
        return out;
    }

    /** The column of a built-in sort key; {@code slug} and {@code publishedAt} live in the embedded publication. */
    private static Expression<?> builtIn(String key, Root<Model> root) {
        return switch (key) {
            case "slug" -> root.get("publication").get("slug");
            case "publishedAt" -> root.get("publication").get("publishedAt");
            default -> root.get(key);
        };
    }

    /**
     * The expression to sort by for a field: its column, or for a link the title of its target. {@code extensionJoins}
     * holds the extension joins made so far for this query, so that each extension table is joined only once.
     */
    private static Expression<?> fieldExpression(CmsTypeDescriptor t, CmsFieldDescriptor f, Root<Model> root,
            CriteriaBuilder cb, CmsTypeRegistry types, Map<Class<?>, From<?, ?>> extensionJoins) {
        From<?, ?> base = root;
        if (isExtensionField(t, f)) {
            // JPA 3.2 "entity join": join an unrelated entity on a condition, here ext.id = root.id, LEFT so items
            // without an extension row still appear.
            base = extensionJoins.computeIfAbsent(f.owner(), c -> {
                var join = root.join(f.owner().asSubclass(Model.class), JoinType.LEFT);
                join.on(cb.equal(join.get("id"), root.get("id")));
                return join;
            });
        }
        if (f.type() == CmsFieldType.LINK) {
            // Sorting by a link sorts by the target's title, so join the target (LEFT: an empty link is just null).
            return base.join(f.name(), JoinType.LEFT).get(linkTitle(types, f));
        }
        return base.get(f.name());
    }
}
