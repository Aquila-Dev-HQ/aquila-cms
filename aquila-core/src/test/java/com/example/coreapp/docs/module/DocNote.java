package com.example.coreapp.docs.module;

import com.example.coreapp.docs.base.AbstractDoc;
import dev.aquilacms.core.Extends;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** An extension whose link is inherited from {@link DocExtensionBase}. */
@Entity
@Table(name = "doc_note")
@Extends(value = AbstractDoc.class, order = 2)
public class DocNote extends DocExtensionBase {

    private String note;

    public String getNote() {
        return note;
    }

    public void setNote(String note) {
        this.note = note;
    }
}
