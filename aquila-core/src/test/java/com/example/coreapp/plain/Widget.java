package com.example.coreapp.plain;

import dev.aquilacms.core.Model;
import jakarta.persistence.Entity;

/** A test entity: gets id and timestamps from {@link Model}. */
@Entity
public class Widget extends Model {

    private String name;

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }
}
