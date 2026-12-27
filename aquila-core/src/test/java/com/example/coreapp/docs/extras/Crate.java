package com.example.coreapp.docs.extras;

import com.example.coreapp.docs.shared.Stamped;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** An entity whose mapped superclass, with its base-typed field, is outside the entity scan. */
@Entity
@Table(name = "crate")
public class Crate extends Stamped {

    private String label;

    public String getLabel() {
        return label;
    }

    public void setLabel(String label) {
        this.label = label;
    }
}
