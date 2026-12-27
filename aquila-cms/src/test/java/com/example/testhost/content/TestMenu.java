package com.example.testhost.content;

import dev.aquilacms.cms.content.CmsField;
import dev.aquilacms.cms.content.CmsType;
import dev.aquilacms.core.Model;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import jakarta.validation.constraints.NotBlank;
import java.util.ArrayList;
import java.util.List;

/**
 * A menu from a module that links to pages without knowing the site's page class: both links are typed with the
 * replaceable base. Not publishable and without a trash; public because of {@code publicApi}.
 */
@Entity
@Table(name = "test_menu")
@CmsType(apiId = "test-menu", publicApi = true)
public class TestMenu extends Model {

    @CmsField(title = true)
    @NotBlank
    private String title;

    @CmsField
    @ManyToOne(fetch = FetchType.LAZY)
    private TestPageBase featured;

    // @JoinTable names the join table, which has one row for each page in a menu; @OrderColumn keeps each page's
    // place in the list there. Both must survive when Aquila points the link at the active class.
    @CmsField
    @ManyToMany
    @JoinTable(
            name = "test_menu_pages",
            joinColumns = @JoinColumn(name = "menu_id"),
            inverseJoinColumns = @JoinColumn(name = "page_id"))
    @OrderColumn(name = "position")
    private List<TestPageBase> pages = new ArrayList<>();

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }

    public TestPageBase getFeatured() { return featured; }
    public void setFeatured(TestPageBase featured) { this.featured = featured; }

    public List<TestPageBase> getPages() { return pages; }
    public void setPages(List<TestPageBase> pages) { this.pages = pages; }
}
