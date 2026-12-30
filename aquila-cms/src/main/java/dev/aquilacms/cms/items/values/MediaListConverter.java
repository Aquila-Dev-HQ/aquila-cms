package dev.aquilacms.cms.items.values;

import dev.aquilacms.cms.content.CmsFieldType;
import java.util.Set;

/** {@code mediaList}: an ordered list of media, sent as ids. */
public class MediaListConverter extends ListConverter {

    /** Each element is handled by a {@link MediaConverter} of its own. */
    public MediaListConverter() {
        super(new MediaConverter(), "must be a list of media ids");
    }

    @Override
    public Set<CmsFieldType> types() {
        return Set.of(CmsFieldType.MEDIA_LIST);
    }
}
