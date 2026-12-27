package com.example.coreapp.docs.module;

import com.example.coreapp.docs.base.AbstractDoc;
import dev.aquilacms.core.Model;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.MapsId;
import jakarta.persistence.OneToOne;

/** Holds the extension link, so that {@link DocNote} inherits it instead of declaring it. */
@MappedSuperclass
public abstract class DocExtensionBase extends Model {

    // @MapsId: this row's id is copied from the doc, so the primary key is also the foreign key. @JoinColumn
    // keeps the column named "id".
    @OneToOne(fetch = FetchType.LAZY)
    @MapsId
    @JoinColumn(name = "id")
    private AbstractDoc target;

    public AbstractDoc getTarget() {
        return target;
    }

    public void setTarget(AbstractDoc target) {
        this.target = target;
    }
}
