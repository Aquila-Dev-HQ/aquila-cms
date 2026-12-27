package dev.aquilacms.cms.items;

import dev.aquilacms.cms.items.values.TargetRef;
import dev.aquilacms.cms.model.CmsReference;
import dev.aquilacms.cms.model.ReferenceKind;
import dev.aquilacms.cms.repository.CmsReferenceRepository;
import dev.aquilacms.cms.types.CmsTypeDescriptor;
import java.util.Set;
import org.springframework.transaction.annotation.Transactional;

/**
 * Keeps the {@code cms_reference} rows of an item: "this item embeds that media file". They are plain
 * (type, id) pairs, not foreign keys, because the item's table belongs to the site. A save doesn't work out what
 * changed: it deletes the item's old rows and inserts the current ones.
 *
 * <p>{@code @Transactional} makes each call join the caller's transaction (or start one), so the delete and the
 * inserts commit together with the item.
 */
@Transactional
public class ItemReferences {

    private final CmsReferenceRepository refs;

    public ItemReferences(CmsReferenceRepository refs) {
        this.refs = refs;
    }

    /** Delete-then-insert: the item's references of this kind become exactly {@code targets}. */
    public void replace(CmsTypeDescriptor t, long id, ReferenceKind kind, Set<TargetRef> targets) {
        refs.deleteBySourceTypeAndSourceIdAndKind(t.apiId(), id, kind);
        refs.saveAll(targets.stream()
                .map(r -> new CmsReference(t.apiId(), id, r.targetType(), r.targetId(), kind)).toList());
    }

    /** Every reference the item holds, whatever the kind (for when the item is deleted for good). */
    public void deleteAll(CmsTypeDescriptor t, long id) {
        refs.deleteBySourceTypeAndSourceId(t.apiId(), id);
    }
}
