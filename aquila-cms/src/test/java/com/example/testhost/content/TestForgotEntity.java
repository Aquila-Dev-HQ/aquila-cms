package com.example.testhost.content;

import dev.aquilacms.cms.content.CmsField;
import dev.aquilacms.cms.content.CmsType;
import dev.aquilacms.core.Model;

/**
 * Deliberately not an {@code @Entity}: a content type whose author forgot the annotation. Hibernate never maps it, so
 * the CMS ignores it and warns at startup (UnmappedCmsTypesIT). It never becomes a type and has no table.
 */
@CmsType(apiId = "test-forgot-entity")
public class TestForgotEntity extends Model {

    @CmsField(title = true)
    private String name;

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
}
