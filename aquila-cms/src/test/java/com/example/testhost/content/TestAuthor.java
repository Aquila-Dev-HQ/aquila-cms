package com.example.testhost.content;

import dev.aquilacms.cms.content.CmsField;
import dev.aquilacms.cms.content.CmsRecords;
import dev.aquilacms.cms.content.CmsType;
import dev.aquilacms.cms.content.SoftDeletable;
import dev.aquilacms.cms.content.SoftDeletion;
import dev.aquilacms.cms.model.MediaAsset;
import dev.aquilacms.core.Model;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import java.util.ArrayList;
import java.util.List;

/**
 * Not publishable (no draft stage) but trashable, and served by the public API because of {@code publicApi}. Its
 * default sort starts with a link to a type the public API doesn't serve: admin lists use it, public lists skip that
 * key (PublicApiIT).
 */
@Entity
@Table(name = "test_author")
@CmsType(apiId = "test-author", publicApi = true, defaultSort = "desk,-updatedAt")
public class TestAuthor extends Model implements SoftDeletable {

    @CmsField(title = true, listed = true)
    private String name;

    @CmsField
    @ManyToOne(fetch = FetchType.LAZY)
    private MediaAsset photo;

    // Links from a public type to a type the public API doesn't serve (test-plain): public reads must hide them.
    // Columns from V5__test_reference_rules.sql.
    @CmsField
    @ManyToOne(fetch = FetchType.LAZY)
    private TestPlain desk;

    @CmsField
    @ManyToMany
    @JoinTable(
            name = "test_author_shelves",
            joinColumns = @JoinColumn(name = "author_id"),
            inverseJoinColumns = @JoinColumn(name = "plain_id"))
    @OrderColumn(name = "position")
    private List<TestPlain> shelves = new ArrayList<>();

    // A list of records in one column, from V10__test_repeater.sql.
    @CmsField
    @CmsRecords
    @Column(length = 20000)
    private List<TestAuthorLink> links = new ArrayList<>();

    @Embedded
    private SoftDeletion softDeletion = new SoftDeletion();

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public MediaAsset getPhoto() { return photo; }
    public void setPhoto(MediaAsset photo) { this.photo = photo; }

    public TestPlain getDesk() { return desk; }
    public void setDesk(TestPlain desk) { this.desk = desk; }

    public List<TestPlain> getShelves() { return shelves; }
    public void setShelves(List<TestPlain> shelves) { this.shelves = shelves; }

    public List<TestAuthorLink> getLinks() { return links; }
    public void setLinks(List<TestAuthorLink> links) { this.links = links; }

    @Override
    public SoftDeletion getSoftDeletion() { return softDeletion; }
}
