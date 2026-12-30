package dev.aquilacms.cms.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * An uploaded file's metadata; the bytes live on disk at {@code storedPath}.
 *
 * <p>{@code @Entity(name = "CmsMediaAsset")} prefixes the JPA entity name, so that it cannot collide with a host entity
 * called {@code MediaAsset}.
 */
@Entity(name = "CmsMediaAsset")
@Table(name = "cms_media_asset")
public class MediaAsset {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // The name the file was uploaded with, cleaned (see MediaService). Shown in the admin and used in the public URL;
    // never a path on disk.
    @Column(nullable = false)
    private String filename;

    // The name MediaStorage gave the bytes (a random UUID plus extension), which is what it loads and deletes by.
    @Column(name = "stored_path", nullable = false, unique = true)
    private String storedPath;

    // Decided from the file's content at upload (see MediaTypeSniffer), not from what the client claimed.
    @Column(name = "mime_type", nullable = false, length = 100)
    private String mimeType;

    @Column(name = "size_bytes", nullable = false)
    private long sizeBytes;

    // Pixels. Both null for a file that is not a raster image (a PDF, an SVG) or whose header could not be read.
    private Integer width;

    private Integer height;

    @Column(name = "alt_text", length = 500)
    private String altText;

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

    public Long getId() { return id; }
    public String getFilename() { return filename; }
    public void setFilename(String filename) { this.filename = filename; }
    public String getStoredPath() { return storedPath; }
    public void setStoredPath(String storedPath) { this.storedPath = storedPath; }
    public String getMimeType() { return mimeType; }
    public void setMimeType(String mimeType) { this.mimeType = mimeType; }
    public long getSizeBytes() { return sizeBytes; }
    public void setSizeBytes(long sizeBytes) { this.sizeBytes = sizeBytes; }
    public Integer getWidth() { return width; }
    public void setWidth(Integer width) { this.width = width; }
    public Integer getHeight() { return height; }
    public void setHeight(Integer height) { this.height = height; }
    public String getAltText() { return altText; }
    public void setAltText(String altText) { this.altText = altText; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
