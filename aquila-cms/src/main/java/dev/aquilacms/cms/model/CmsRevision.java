package dev.aquilacms.cms.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.time.Instant;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * A saved-but-not-live edit of a published item: the form's field values as JSON, keyed by field name. The item's own
 * row (in the site's table) stays untouched until Publish. At most one PENDING revision exists per item.
 */
@Entity(name = "CmsRevision")
@Table(name = "cms_revision")
public class CmsRevision {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // The apiId of the item's content type; with entityId it names the item, as in CmsReference (no foreign key).
    @Column(name = "entity_type", nullable = false, length = 100)
    private String entityType;

    @Column(name = "entity_id", nullable = false)
    private long entityId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private RevisionState state = RevisionState.PENDING;

    // A Java String has no fixed length, so we tell Hibernate to treat it as a long text column (a CLOB on H2, text
    // on PostgreSQL). Without this it would expect varchar(255) and schema validation would fail.
    @JdbcTypeCode(SqlTypes.LONG32VARCHAR)
    @Column(name = "data_json", nullable = false)
    private String dataJson;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    // Lifecycle callbacks: Hibernate calls these just before INSERT / UPDATE.
    @PrePersist
    void onCreate() {
        createdAt = Instant.now();
        updatedAt = createdAt;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }

    protected CmsRevision() {} // JPA

    /** A new {@code PENDING} revision of item {@code entityId} of the type whose apiId is {@code entityType}. */
    public CmsRevision(String entityType, long entityId, String dataJson) {
        this.entityType = entityType;
        this.entityId = entityId;
        this.dataJson = dataJson;
    }

    public Long getId() { return id; }
    public String getEntityType() { return entityType; }
    public long getEntityId() { return entityId; }
    public RevisionState getState() { return state; }
    public String getDataJson() { return dataJson; }
    public void setDataJson(String dataJson) { this.dataJson = dataJson; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
