package com.example.testhost.content;

import dev.aquilacms.cms.content.CmsField;
import dev.aquilacms.cms.content.CmsRecords;
import dev.aquilacms.core.Extends;
import dev.aquilacms.cms.model.MediaAsset;
import dev.aquilacms.core.Model;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapsId;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import jakarta.validation.constraints.Size;
import java.util.ArrayList;
import java.util.List;

/**
 * An extension of {@link TestPost}: a side table sharing the post's id, adding fields without touching the post
 * class. {@code @MapsId} says "my id is the id of the entity in {@code target}".
 */
@Entity
@Table(name = "test_post_seo")
@Extends(TestPost.class)
public class TestPostSeo extends Model {

    // The join column is named "id" because Model's id column is "id" and, under @MapsId, they are one column.
    @OneToOne
    @MapsId
    @JoinColumn(name = "id")
    private TestPost target;

    @CmsField
    @Size(max = 160)
    private String metaDescription;

    // A media reference held by the extension: "used by" must name the post, not this class.
    @CmsField
    @ManyToOne(fetch = FetchType.LAZY)
    private MediaAsset ogImage;

    // A link from the extension to a type the public API doesn't serve (test-plain): left out of the public API like
    // the type's own such links (PublicApiIT). Column from V7__test_review_fixtures.sql.
    @CmsField
    @ManyToOne(fetch = FetchType.LAZY)
    private TestPlain sponsor;

    // A list of records on an extension. Column from V10__test_repeater.sql.
    @CmsField
    @CmsRecords
    @Column(length = 20000)
    private List<TestAuthorLink> sources = new ArrayList<>();

    public TestPost getTarget() { return target; }
    public void setTarget(TestPost target) { this.target = target; }

    public String getMetaDescription() { return metaDescription; }
    public void setMetaDescription(String metaDescription) { this.metaDescription = metaDescription; }

    public MediaAsset getOgImage() { return ogImage; }
    public void setOgImage(MediaAsset ogImage) { this.ogImage = ogImage; }

    public TestPlain getSponsor() { return sponsor; }
    public void setSponsor(TestPlain sponsor) { this.sponsor = sponsor; }

    public List<TestAuthorLink> getSources() { return sources; }
    public void setSources(List<TestAuthorLink> sources) { this.sources = sources; }
}
