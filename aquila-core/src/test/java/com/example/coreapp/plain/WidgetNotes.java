package com.example.coreapp.plain;

import dev.aquilacms.core.Extends;
import dev.aquilacms.core.Model;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.MapsId;
import jakarta.persistence.OneToOne;

/** Test extension: extra columns for {@link Widget}, in a table whose primary key is the widget's id. */
@Entity
@Extends(Widget.class)
public class WidgetNotes extends Model {

    // @MapsId: this row's id is copied from the widget, so there is at most one notes row per widget.
    @OneToOne(fetch = FetchType.LAZY)
    @MapsId
    private Widget target;

    private String notes;

    public Widget getTarget() {
        return target;
    }

    public void setTarget(Widget target) {
        this.target = target;
    }

    public String getNotes() {
        return notes;
    }

    public void setNotes(String notes) {
        this.notes = notes;
    }
}
