package dev.aquilacms.cms.items.values;

import dev.aquilacms.cms.types.CmsLabels;
import dev.aquilacms.cms.types.CmsTypeRegistry;

/** What a converter needs to turn an entity value into JSON; one is built per read, never kept. */
public record ReadContext(ReadMode mode, String publicBaseUrl, CmsTypeRegistry types, CmsLabels labels) {}
