package com.example.coreapp.docs.base;

import com.example.coreapp.docs.module.Shelf;
import dev.aquilacms.core.Model;
import jakarta.persistence.FetchType;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MappedSuperclass;

/**
 * The replaceable base a "module" ships. {@code @MappedSuperclass} means it has no table of its own (its fields
 * become columns of each subclass's table), so Hibernate cannot point a foreign key at it unless
 * something names the real class.
 */
@MappedSuperclass
public abstract class AbstractDoc extends Model {

    private String title;

    // Typed with the base itself: whichever class is active must point at its own table.
    @ManyToOne(fetch = FetchType.LAZY)
    private AbstractDoc parent;

    // An ordinary association to a real entity. It is the owning side (it has the column) of Shelf.contents.
    @ManyToOne(fetch = FetchType.LAZY)
    private Shelf shelf;

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public AbstractDoc getParent() {
        return parent;
    }

    public void setParent(AbstractDoc parent) {
        this.parent = parent;
    }

    public Shelf getShelf() {
        return shelf;
    }

    public void setShelf(Shelf shelf) {
        this.shelf = shelf;
    }
}
