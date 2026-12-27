package dev.aquilacms.cms.items.values;

import dev.aquilacms.cms.content.CmsFieldType;
import dev.aquilacms.cms.controller.dto.MediaView;
import dev.aquilacms.cms.model.MediaAsset;
import dev.aquilacms.cms.service.MediaUrls;
import dev.aquilacms.cms.types.CmsFieldDescriptor;
import dev.aquilacms.cms.types.CmsTypeRegistry;
import java.util.Set;

/** {@code media}: one {@link MediaAsset}. The request carries its id; JSON shows a {@link MediaView}. */
public class MediaConverter implements FieldConverter {

    @Override
    public Set<CmsFieldType> types() {
        return Set.of(CmsFieldType.MEDIA);
    }

    @Override
    public Object read(Object entityValue, CmsFieldDescriptor f, ReadContext ctx) {
        if (entityValue == null) {
            return null;
        }
        MediaAsset a = (MediaAsset) entityValue;
        return new MediaView(a.getId(), MediaUrls.url(ctx.publicBaseUrl(), a.getId(), a.getFilename()),
                a.getAltText(), a.getWidth(), a.getHeight(), a.getMimeType());
    }

    @Override
    public Object write(Object requestValue, CmsFieldDescriptor f, WriteContext ctx) {
        if (requestValue == null) {
            return null;
        }
        long id = LinkTargets.toId(requestValue, "must be a media id");
        // em.find is "SELECT by primary key": null when there is no such row.
        MediaAsset asset = ctx.em().find(MediaAsset.class, id);
        if (asset == null) {
            throw new FieldValueException("media #" + id + " not found");
        }
        return asset;
    }

    @Override
    public Object toRequest(Object entityValue, CmsFieldDescriptor f) {
        return entityValue == null ? null : ((MediaAsset) entityValue).getId();
    }

    @Override
    public Set<TargetRef> references(Object entityValue, CmsFieldDescriptor f, CmsTypeRegistry types) {
        return entityValue == null ? Set.of() : Set.of(new TargetRef(TargetRef.MEDIA, ((MediaAsset) entityValue).getId()));
    }
}
