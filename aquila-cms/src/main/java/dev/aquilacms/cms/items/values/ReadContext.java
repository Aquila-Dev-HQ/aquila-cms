package dev.aquilacms.cms.items.values;

import dev.aquilacms.cms.types.CmsLabels;
import dev.aquilacms.cms.types.CmsTypeRegistry;

/**
 * What a converter needs to turn an entity value into JSON; one is built per read, never kept.
 *
 * @param mode          who is reading, which decides what a link or a list of records may show
 * @param publicBaseUrl the configured address that media URLs are made absolute with; null when none is set
 * @param types         the CMS types, to find a linked item's type and title
 * @param labels        the site's label lookup; none of the CMS's own converters uses it
 */
public record ReadContext(ReadMode mode, String publicBaseUrl, CmsTypeRegistry types, CmsLabels labels) {}
