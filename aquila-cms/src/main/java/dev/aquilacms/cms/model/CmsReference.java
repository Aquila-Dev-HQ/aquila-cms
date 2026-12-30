package dev.aquilacms.cms.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * "Source row points at target row", stored as plain (type, id) pairs instead of foreign keys, because the source is
 * a table the site owns and the CMS cannot add constraints to it. An id alone would be ambiguous, so the type column
 * says which table the id belongs to. Used to answer "where is this media used?".
 *
 * <p>{@code @Entity(name = "CmsReference")} keeps the JPA entity name prefixed so it cannot collide with a host entity.
 */
@Entity(name = "CmsReference")
@Table(name = "cms_reference")
public class CmsReference {

    /** The {@code targetType} of references to {@link MediaAsset}s. */
    public static final String MEDIA = "cms-media";

    // IDENTITY: the database assigns the id when the row is inserted (an auto-increment column).
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // The apiId of the content type whose item holds the reference.
    @Column(name = "source_type", nullable = false, length = 100)
    private String sourceType;

    @Column(name = "source_id", nullable = false)
    private long sourceId;

    // What is pointed at: MEDIA for a media file, otherwise the apiId of the linked item's content type.
    @Column(name = "target_type", nullable = false, length = 100)
    private String targetType;

    @Column(name = "target_id", nullable = false)
    private long targetId;

    // STRING stores the constant's name; ORDINAL would break if the enum were ever reordered.
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private ReferenceKind kind;

    protected CmsReference() {} // JPA needs a no-arg constructor to build instances when loading rows

    public CmsReference(String sourceType, long sourceId, String targetType, long targetId, ReferenceKind kind) {
        this.sourceType = sourceType;
        this.sourceId = sourceId;
        this.targetType = targetType;
        this.targetId = targetId;
        this.kind = kind;
    }

    public Long getId() { return id; }
    public String getSourceType() { return sourceType; }
    public long getSourceId() { return sourceId; }
    public String getTargetType() { return targetType; }
    public long getTargetId() { return targetId; }
    public ReferenceKind getKind() { return kind; }
}
