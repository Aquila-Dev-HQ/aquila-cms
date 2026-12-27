package com.example.testhost.content;

import dev.aquilacms.cms.content.CmsField;
import dev.aquilacms.cms.content.CmsFieldType;
import dev.aquilacms.cms.content.CmsRecords;
import dev.aquilacms.cms.content.CmsType;
import dev.aquilacms.cms.content.Publishable;
import dev.aquilacms.cms.content.Publication;
import dev.aquilacms.cms.content.SoftDeletable;
import dev.aquilacms.cms.content.SoftDeletion;
import dev.aquilacms.cms.model.MediaAsset;
import dev.aquilacms.core.Model;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * The CMS's main test entity, covering every field type. It is what a site author writes: a JPA entity ({@code @Entity}
 * marks a class that Hibernate maps to a table, one object per row) plus {@code @CmsType}/{@code @CmsField}
 * saying what the CMS may show. Its table comes from the host migration V3__test_content.sql.
 */
@Entity
@Table(name = "test_post")
@CmsType(apiId = "test-post")
public class TestPost extends Model implements Publishable, SoftDeletable {

    @CmsField(title = true, listed = true, searchable = true)
    @NotBlank
    @Size(max = 200)
    private String title;

    @CmsField(type = CmsFieldType.LONG_TEXT)
    @Size(max = 500)
    private String summary;

    // Long text in one portable migration: a large varchar. The "big text" column types differ per database (H2 CLOB,
    // PostgreSQL text) and Hibernate's @Lob String means `oid` on PostgreSQL, so a site that must run on both with one
    // migration uses a long varchar like this. A single-vendor site can use @Lob or @JdbcTypeCode(LONG32VARCHAR)
    // with its vendor's type (as the CMS's own cms_revision.data_json does, with a migration per vendor).
    @CmsField(type = CmsFieldType.RICH_TEXT)
    @Column(length = 20000)
    private String body;

    @CmsField
    @Min(0)
    private Integer views;

    @CmsField
    private BigDecimal rating;

    @CmsField(filterable = true)
    private Boolean featured;

    @CmsField
    private LocalDate eventDate;

    @CmsField
    private Instant happensAt;

    // Stored as the enum constant's name ("NEWS"), so reordering the enum never corrupts data.
    @CmsField(filterable = true, listed = true)
    @Enumerated(EnumType.STRING)
    private TestCategory category;

    // LAZY = load the author only when touched; JPA's default for @ManyToOne loads it together with the post.
    @CmsField(filterable = true, listed = true)
    @ManyToOne(fetch = FetchType.LAZY)
    private TestAuthor author;

    // Media is referenced by plain id: cover_id has no foreign key to the CMS's media table.
    @CmsField
    @ManyToOne(fetch = FetchType.LAZY)
    private MediaAsset cover;

    // @OrderColumn stores each element's list position in a "position" column, so the order survives a reload.
    @CmsField
    @ManyToMany
    @JoinTable(
            name = "test_post_gallery",
            joinColumns = @JoinColumn(name = "post_id"),
            inverseJoinColumns = @JoinColumn(name = "media_id"))
    @OrderColumn(name = "position")
    private List<MediaAsset> gallery = new ArrayList<>();

    // @ElementCollection = a list of plain values kept in its own table, with no entity on the other side.
    @CmsField
    @ElementCollection
    @CollectionTable(name = "test_post_tags", joinColumns = @JoinColumn(name = "post_id"))
    @Column(name = "tag")
    @OrderColumn(name = "position")
    private List<String> tags = new ArrayList<>();

    @CmsField
    @ManyToMany
    @JoinTable(
            name = "test_post_related",
            joinColumns = @JoinColumn(name = "post_id"),
            inverseJoinColumns = @JoinColumn(name = "author_id"))
    @OrderColumn(name = "position")
    private List<TestAuthor> related = new ArrayList<>();

    // A mixed list of records: each is one of TestSection's subclasses. Column from V10__test_repeater.sql.
    @CmsField
    @CmsRecords
    @Column(length = 100000)
    private List<TestSection> sections = new ArrayList<>();

    // No @CmsField: invisible to the CMS (not in the form, not in the public API).
    private String internalNote;

    @Embedded
    private Publication publication = new Publication();

    @Embedded
    private SoftDeletion softDeletion = new SoftDeletion();

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }

    public String getSummary() { return summary; }
    public void setSummary(String summary) { this.summary = summary; }

    public String getBody() { return body; }
    public void setBody(String body) { this.body = body; }

    public Integer getViews() { return views; }
    public void setViews(Integer views) { this.views = views; }

    public BigDecimal getRating() { return rating; }
    public void setRating(BigDecimal rating) { this.rating = rating; }

    public Boolean getFeatured() { return featured; }
    public void setFeatured(Boolean featured) { this.featured = featured; }

    public LocalDate getEventDate() { return eventDate; }
    public void setEventDate(LocalDate eventDate) { this.eventDate = eventDate; }

    public Instant getHappensAt() { return happensAt; }
    public void setHappensAt(Instant happensAt) { this.happensAt = happensAt; }

    public TestCategory getCategory() { return category; }
    public void setCategory(TestCategory category) { this.category = category; }

    public TestAuthor getAuthor() { return author; }
    public void setAuthor(TestAuthor author) { this.author = author; }

    public MediaAsset getCover() { return cover; }
    public void setCover(MediaAsset cover) { this.cover = cover; }

    public List<MediaAsset> getGallery() { return gallery; }
    public void setGallery(List<MediaAsset> gallery) { this.gallery = gallery; }

    public List<String> getTags() { return tags; }
    public void setTags(List<String> tags) { this.tags = tags; }

    public List<TestAuthor> getRelated() { return related; }
    public void setRelated(List<TestAuthor> related) { this.related = related; }

    public List<TestSection> getSections() { return sections; }
    public void setSections(List<TestSection> sections) { this.sections = sections; }

    public String getInternalNote() { return internalNote; }
    public void setInternalNote(String internalNote) { this.internalNote = internalNote; }

    @Override
    public Publication getPublication() { return publication; }

    @Override
    public SoftDeletion getSoftDeletion() { return softDeletion; }
}
