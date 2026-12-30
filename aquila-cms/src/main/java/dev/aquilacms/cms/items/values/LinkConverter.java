package dev.aquilacms.cms.items.values;

import dev.aquilacms.cms.content.CmsFieldType;
import dev.aquilacms.cms.content.Publishable;
import dev.aquilacms.cms.controller.dto.LinkView;
import dev.aquilacms.cms.types.CmsFieldDescriptor;
import dev.aquilacms.cms.types.CmsTypeDescriptor;
import dev.aquilacms.cms.types.CmsTypeRegistry;
import dev.aquilacms.core.Model;
import java.util.Set;

/**
 * {@code link}: another content item. The request carries its id; JSON shows a {@link LinkView}. The public API shows
 * {@code null} for a target that is unpublished or trashed, so a draft doesn't leak through a link. A field linking
 * to a type the public API doesn't serve never gets here in a public read: it is left out of the public API
 * altogether ({@code CmsTypeRegistry.inPublicApi}); {@link LinkTargets#visibleInPublic} still checks the type too.
 */
public class LinkConverter implements FieldConverter {

    @Override
    public Set<CmsFieldType> types() {
        return Set.of(CmsFieldType.LINK);
    }

    /**
     * A {@link LinkView}: the target's id, its title and, when it is {@link Publishable}, its slug. Null in a public
     * read when the public may not see the target.
     */
    @Override
    public Object read(Object entityValue, CmsFieldDescriptor f, ReadContext ctx) {
        if (entityValue == null) {
            return null;
        }
        Model target = (Model) entityValue;
        if (ctx.mode() == ReadMode.PUBLIC && !LinkTargets.visibleInPublic(ctx.types(), target)) {
            return null;
        }
        String slug = target instanceof Publishable p ? p.getPublication().getSlug() : null;
        return new LinkView(target.getId(), LinkTargets.title(ctx.types(), target), slug);
    }

    /**
     * Looks the target up by its id. Refused when the value is not a positive whole number, or when there is no such
     * item or it is in the trash.
     */
    @Override
    public Object write(Object requestValue, CmsFieldDescriptor f, WriteContext ctx) {
        if (requestValue == null) {
            return null;
        }
        long id = LinkTargets.toId(requestValue, "must be an item id");
        Object target = ctx.em().find(f.linkTarget(), id);
        if (target == null || LinkTargets.isTrashed(target)) {
            String type = ctx.types().forClass(f.linkTarget()).map(CmsTypeDescriptor::apiId).orElse(f.linkTarget().getSimpleName());
            throw new FieldValueException(type + " #" + id + " not found");
        }
        return target;
    }

    @Override
    public Object toRequest(Object entityValue, CmsFieldDescriptor f) {
        return entityValue == null ? null : ((Model) entityValue).getId();
    }

    /** The linked item, under its type's apiId; nothing for null. */
    @Override
    public Set<TargetRef> references(Object entityValue, CmsFieldDescriptor f, CmsTypeRegistry types) {
        if (entityValue == null) {
            return Set.of();
        }
        return Set.of(new TargetRef(types.forClass(f.linkTarget()).orElseThrow().apiId(), ((Model) entityValue).getId()));
    }
}
