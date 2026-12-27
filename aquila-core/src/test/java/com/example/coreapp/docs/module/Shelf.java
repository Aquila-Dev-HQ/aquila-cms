package com.example.coreapp.docs.module;

import com.example.coreapp.docs.base.AbstractDoc;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OneToOne;
import jakarta.persistence.OrderBy;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import java.util.ArrayList;
import java.util.List;

/**
 * A module entity with every kind of association to the replaceable base. Each field carries a setting that
 * would visibly break if an XML override lost it (a column name, a join table, an order, a cascade).
 */
@Entity
@Table(name = "shelf")
public class Shelf extends Labelled {

    // Cascade PERSIST: saving the shelf also saves a new featured doc. JPA doesn't do that unless asked.
    @ManyToOne(cascade = CascadeType.PERSIST)
    private AbstractDoc featured;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "cover_doc_id")
    private AbstractDoc cover;

    // @JoinTable names the join table, which has one row for each doc on a shelf; @OrderColumn stores each
    // doc's place in the list as a number in that table.
    @ManyToMany
    @JoinTable(name = "shelf_docs", joinColumns = @JoinColumn(name = "shelf_id"),
            inverseJoinColumns = @JoinColumn(name = "doc_id"))
    @OrderColumn(name = "position")
    private List<AbstractDoc> docs = new ArrayList<>();

    // @OrderBy stores nothing: it adds an ORDER BY to the query that loads the list.
    @ManyToMany
    @JoinTable(name = "shelf_tagged", joinColumns = @JoinColumn(name = "shelf_id"),
            inverseJoinColumns = @JoinColumn(name = "doc_id"))
    @OrderBy("title DESC")
    private List<AbstractDoc> tagged = new ArrayList<>();

    // mappedBy: the other side (AbstractDoc.shelf) owns the column; this side only reads it.
    @OneToMany(mappedBy = "shelf")
    private List<AbstractDoc> contents = new ArrayList<>();

    // A one-to-many that only this side knows about. @JoinColumn puts the foreign key in the docs' table; without it
    // JPA would create a join table. @OrderColumn keeps each doc's place in the list, in that same table.
    @OneToMany
    @JoinColumn(name = "pinned_shelf_id")
    @OrderColumn(name = "pin_position")
    private List<AbstractDoc> pinned = new ArrayList<>();

    public AbstractDoc getFeatured() {
        return featured;
    }

    public void setFeatured(AbstractDoc featured) {
        this.featured = featured;
    }

    public AbstractDoc getCover() {
        return cover;
    }

    public void setCover(AbstractDoc cover) {
        this.cover = cover;
    }

    public List<AbstractDoc> getDocs() {
        return docs;
    }

    public void setDocs(List<AbstractDoc> docs) {
        this.docs = docs;
    }

    public List<AbstractDoc> getTagged() {
        return tagged;
    }

    public void setTagged(List<AbstractDoc> tagged) {
        this.tagged = tagged;
    }

    public List<AbstractDoc> getContents() {
        return contents;
    }

    public void setContents(List<AbstractDoc> contents) {
        this.contents = contents;
    }

    public List<AbstractDoc> getPinned() {
        return pinned;
    }

    public void setPinned(List<AbstractDoc> pinned) {
        this.pinned = pinned;
    }
}
