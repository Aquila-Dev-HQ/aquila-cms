package dev.aquilacms.cms.items.values;

import dev.aquilacms.cms.content.CmsFieldType;
import java.util.Set;

/** {@code mediaList}: an ordered list of media, sent as ids. */
public class MediaListConverter extends ListConverter {

    public MediaListConverter() {
        super(new MediaConverter(), "must be a list of media ids");
    }

    @Override
    public Set<CmsFieldType> types() {
        return Set.of(CmsFieldType.MEDIA_LIST);
    }
}
