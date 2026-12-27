package dev.aquilacms.cms.content;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.time.Instant;

/** The column a {@link SoftDeletable} entity needs: when the item was moved to the trash, or {@code null}. */
@Embeddable
public class SoftDeletion {

    @Column(name = "deleted_at")
    private Instant deletedAt;

    public Instant getDeletedAt() {
        return deletedAt;
    }

    public void setDeletedAt(Instant deletedAt) {
        this.deletedAt = deletedAt;
    }
}
