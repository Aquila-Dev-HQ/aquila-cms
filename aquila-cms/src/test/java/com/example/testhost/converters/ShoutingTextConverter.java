package com.example.testhost.converters;

import dev.aquilacms.cms.items.values.TextConverter;
import dev.aquilacms.cms.items.values.WriteContext;
import dev.aquilacms.cms.types.CmsFieldDescriptor;

/**
 * What a site's own converter looks like: a subclass (or any {@code FieldConverter}) declared in the site's package.
 * It has to live outside {@code dev.aquilacms.cms}, because the CMS treats converters in its own package as built-ins
 * that a site's converter replaces.
 */
public class ShoutingTextConverter extends TextConverter {

    @Override
    public Object write(Object requestValue, CmsFieldDescriptor f, WriteContext ctx) {
        Object v = super.write(requestValue, f, ctx);
        return v == null ? null : ((String) v).toUpperCase();
    }
}
