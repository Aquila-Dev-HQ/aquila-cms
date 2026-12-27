package com.example.coreapp.docs.module;

import com.example.coreapp.docs.base.AbstractDoc;
import dev.aquilacms.core.Extends;
import dev.aquilacms.core.Model;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapsId;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;

/** An extension that declares its link itself, typed with the base because a module can't know the site's class. */
@Entity
@Table(name = "doc_seo")
@Extends(AbstractDoc.class)
public class DocSeo extends Model {

    // @MapsId: this row's id is copied from the doc, so the primary key is also the foreign key. @JoinColumn
    // keeps the column named "id".
    @OneToOne(fetch = FetchType.LAZY)
    @MapsId
    @JoinColumn(name = "id")
    private AbstractDoc target;

    private String metaDescription;

    public AbstractDoc getTarget() {
        return target;
    }

    public void setTarget(AbstractDoc target) {
        this.target = target;
    }

    public String getMetaDescription() {
        return metaDescription;
    }

    public void setMetaDescription(String metaDescription) {
        this.metaDescription = metaDescription;
    }
}
