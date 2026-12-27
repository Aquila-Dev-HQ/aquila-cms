package com.example.testhost.content;

import dev.aquilacms.cms.content.CmsField;
import dev.aquilacms.core.Extends;
import dev.aquilacms.core.Model;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapsId;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import jakarta.validation.constraints.Size;

/**
 * An extension of whichever page is active, as an SEO module would ship it: both {@code @Extends} and the link name
 * only the base. Otherwise the same shape as {@link TestPostSeo}, which extends one fixed class.
 */
@Entity
@Table(name = "test_page_seo")
@Extends(TestPageBase.class)
public class TestPageSeo extends Model {

    // @MapsId = "my id is the target's id", so the join column is the id column.
    @OneToOne(fetch = FetchType.LAZY)
    @MapsId
    @JoinColumn(name = "id")
    private TestPageBase target;

    @CmsField
    @Size(max = 160)
    private String metaDescription;

    public TestPageBase getTarget() { return target; }
    public void setTarget(TestPageBase target) { this.target = target; }

    public String getMetaDescription() { return metaDescription; }
    public void setMetaDescription(String metaDescription) { this.metaDescription = metaDescription; }
}
