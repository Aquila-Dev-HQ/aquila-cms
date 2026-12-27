package com.example.testhost.content;

import dev.aquilacms.cms.content.CmsField;
import dev.aquilacms.cms.content.CmsType;
import dev.aquilacms.cms.content.Publishable;
import dev.aquilacms.cms.content.Publication;
import dev.aquilacms.core.Model;
import jakarta.persistence.Embedded;
import jakarta.persistence.FetchType;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MappedSuperclass;
import jakarta.validation.constraints.NotBlank;

/**
 * A replaceable base, as a pages module would ship it: {@link TestDefaultPage} is the module's own page, and a site may
 * put its own class in its place. {@code @MappedSuperclass} means it has no table; its fields become columns of each
 * subclass's table. {@code @CmsType} is inherited, so whichever page is active is the content type "test-page".
 */
@MappedSuperclass
@CmsType(apiId = "test-page")
public abstract class TestPageBase extends Model implements Publishable {

    @CmsField(title = true)
    @NotBlank
    private String title;

    // Typed with the base, because the module can't know the site's class. JPA alone would refuse this (a class with no
    // table can't be the target of a foreign key); at startup Aquila tells Hibernate which page class is active.
    @CmsField
    @ManyToOne(fetch = FetchType.LAZY)
    private TestPageBase parent;

    @Embedded
    private Publication publication = new Publication();

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }

    public TestPageBase getParent() { return parent; }
    public void setParent(TestPageBase parent) { this.parent = parent; }

    @Override
    public Publication getPublication() { return publication; }
}
