package com.example.coreapp.docs.module;

import com.example.coreapp.docs.base.AbstractDoc;
import dev.aquilacms.core.Model;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MappedSuperclass;

/** One base-typed field shared by two unrelated entities, {@link Shelf} and {@link Rack}. */
@MappedSuperclass
public abstract class Labelled extends Model {

    // The column name is not Hibernate's own choice (label_id), so a test can tell when @JoinColumn gets lost.
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "label_doc_id")
    private AbstractDoc label;

    public AbstractDoc getLabel() {
        return label;
    }

    public void setLabel(AbstractDoc label) {
        this.label = label;
    }
}
