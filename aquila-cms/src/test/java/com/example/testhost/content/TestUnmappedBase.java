package com.example.testhost.content;

import dev.aquilacms.cms.content.CmsType;
import dev.aquilacms.core.Model;

/**
 * An abstract {@code @CmsType} base that isn't an entity: a legitimate shape (entities extending it inherit
 * {@code @CmsType}), so startup must not warn about it (UnmappedCmsTypesIT).
 */
@CmsType(apiId = "test-unmapped-base")
public abstract class TestUnmappedBase extends Model {
}
