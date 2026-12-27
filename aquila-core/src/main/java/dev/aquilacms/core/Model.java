package dev.aquilacms.core;

import jakarta.persistence.Column;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

/**
 * Base class for every Aquila entity: an id and created/updated timestamps.
 *
 * <p>{@code @MappedSuperclass} means "this class is not a table itself; its fields become columns
 * of each subclass's own table". So every entity's table has the columns {@code id}, {@code created_at} and
 * {@code updated_at}.
 */
@MappedSuperclass
public abstract class Model {

    // IDENTITY = the database assigns the id when the row is inserted (auto-increment).
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public Long getId() {
        return id;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    /**
     * JPA lifecycle callback, run by Hibernate just before the INSERT. Truncated to microseconds
     * because that is what the database column stores, so the in-memory value equals what a reload returns.
     */
    @PrePersist
    void aquilaOnCreate() {
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        createdAt = now;
        updatedAt = now;
    }

    /** Run just before an UPDATE, only when the entity actually changed. */
    @PreUpdate
    void aquilaOnUpdate() {
        updatedAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
    }
}
