package dev.aquilacms.cms.items.values;

import dev.aquilacms.cms.content.CmsFieldType;
import java.util.Set;

/** {@code links}: an ordered list of linked items, sent as ids. */
public class LinksConverter extends ListConverter {

    /** Each element is handled by a {@link LinkConverter} of its own. */
    public LinksConverter() {
        super(new LinkConverter(), "must be a list of item ids");
    }

    @Override
    public Set<CmsFieldType> types() {
        return Set.of(CmsFieldType.LINKS);
    }
}
